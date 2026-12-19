"""唯一事实写入口：同事务归并事实、版本校验、来源、治理、审计及 Outbox。"""
import json
from collections import defaultdict
from datetime import datetime, timezone
from typing import Callable
from uuid import uuid4

from etl.config import Policy, load_policy
from etl.clean import name_normalize
from etl.dedup import compare, content_fingerprint, digest, exact_key
from etl.disambig import disambiguate
from etl.models import Author, CleanedRecord, Decision, MergeResult, Receipt, Scholar
from etl.merge.database import Database, Session


class Conflict(ValueError):
    """旧版本、同版本异内容或幂等键复用；调用方应重读而非覆盖。"""


def json_text(value: object) -> str:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def identifier(*parts: object) -> int:
    return int(digest(parts)[:15], 16) + 1


def now() -> str:
    return datetime.now(timezone.utc).replace(tzinfo=None).isoformat(sep=" ", timespec="microseconds")


def audit(db: Session, receipt: Receipt, action: str, object_type: str, object_id: object,
          before: object, after: object, *, result: str = "applied") -> None:
    db.execute("INSERT INTO sys_audit_log (id,trace_id,actor_type,action,object_type,object_id,before_value,after_value,result,created_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
               (identifier(uuid4().hex), receipt.trace_id, "system", action, object_type, str(object_id),
                json_text(before), json_text(after), result, now()))


def state(db: Session, output_id: int) -> dict | None:
    row = db.one("SELECT after_value FROM sys_audit_log WHERE object_type='output' AND object_id=? AND action='etl.merge' ORDER BY created_at DESC,id DESC LIMIT 1", (str(output_id),))
    if row is None:
        return None
    return json.loads(row["after_value"]) if isinstance(row["after_value"], str) else row["after_value"]




SMALL_CORPUS = 500
GRAM_BUCKET_LIMIT = 32


def _title_grams(value: str) -> set[str]:
    """标题四字符片段，用于万级语料下召回近似标题候选。"""
    return {value[index:index + 4] for index in range(max(0, len(value) - 3))} if value else set()


class _FactIndex:
    """事务内成果候选索引；小语料全量比对，大语料按标识/精确键/标题片段召回。"""

    def __init__(self) -> None:
        self.signature: tuple[int, int, int, int, int] | None = None
        self.snapshots: dict[int, list[CleanedRecord]] = {}
        self.by_doi: dict[str, set[int]] = defaultdict(set)
        self.by_patent: dict[str, set[int]] = defaultdict(set)
        self.by_exact: dict[str, set[int]] = defaultdict(set)
        self.by_title: dict[str, set[int]] = defaultdict(set)
        self.by_gram: dict[str, set[int]] = defaultdict(set)
        self._grams_by_output: dict[int, set[str]] = {}

    @staticmethod
    def db_signature(db: Session) -> tuple[int, int, int, int, int]:
        row = db.one("SELECT COUNT(*) AS n, COALESCE(SUM(version),0) AS sv, COALESCE(MAX(id),0) AS mid, "
                     "COALESCE(MAX(version),0) AS mv FROM out_output WHERE deleted=0 AND merged_into IS NULL")
        audits = db.one("SELECT COUNT(*) AS n FROM sys_audit_log WHERE action='etl.merge' AND object_type='output'")
        return (int(row["n"]), int(row["sv"]), int(row["mid"]), int(row["mv"]), int(audits["n"]))

    @classmethod
    def build(cls, db: Session) -> "_FactIndex":
        """从最近一次归并审计快照重建候选索引，保持重启后的等价判定。"""
        index = cls()
        latest: dict[str, object] = {}
        for row in db.all("SELECT object_id, after_value FROM sys_audit_log "
                          "WHERE action='etl.merge' AND object_type='output' ORDER BY created_at, id"):
            latest[row["object_id"]] = row["after_value"]
        for row in db.all("SELECT id FROM out_output WHERE deleted=0 AND merged_into IS NULL ORDER BY id"):
            raw = latest.get(str(row["id"]))
            if raw is None:
                # 与原逐条扫描行为一致：事实缺少 ETL 归一快照时拒绝猜测。
                raise Conflict("事实缺少 ETL 归一快照，需回源建基线")
            saved = json.loads(raw) if isinstance(raw, str) else raw
            records = [CleanedRecord.model_validate(item) for item in saved["records"]]
            index.put(int(row["id"]), records)
        index.signature = index.db_signature(db)
        return index

    def _remove(self, output_id: int) -> None:
        for record in self.snapshots.pop(output_id, []):
            for mapping, value in (
                (self.by_doi, record.doi_norm), (self.by_patent, record.patent_no),
                (self.by_exact, exact_key(record)), (self.by_title, record.title_norm),
            ):
                if value:
                    bucket = mapping.get(value)
                    if bucket is not None:
                        bucket.discard(output_id)
        for gram in self._grams_by_output.pop(output_id, set()):
            bucket = self.by_gram.get(gram)
            if bucket is not None:
                bucket.discard(output_id)

    def put(self, output_id: int, records: list[CleanedRecord]) -> None:
        self._remove(output_id)
        self.snapshots[output_id] = list(records)
        grams: set[str] = set()
        for record in records:
            for mapping, value in (
                (self.by_doi, record.doi_norm), (self.by_patent, record.patent_no),
                (self.by_exact, exact_key(record)), (self.by_title, record.title_norm),
            ):
                if value:
                    mapping[value].add(output_id)
            grams.update(_title_grams(record.title_norm))
        for gram in grams:
            self.by_gram[gram].add(output_id)
        self._grams_by_output[output_id] = grams

    def candidate_ids(self, record: CleanedRecord) -> set[int]:
        if len(self.snapshots) <= SMALL_CORPUS:
            return set(self.snapshots)
        candidates: set[int] = set()
        for mapping, value in (
            (self.by_doi, record.doi_norm), (self.by_patent, record.patent_no),
            (self.by_exact, exact_key(record)), (self.by_title, record.title_norm),
        ):
            if value:
                candidates.update(mapping.get(value, ()))
        grams = _title_grams(record.title_norm)
        if grams:
            # 只取最稀有且已入库、且桶大小受控的片段；公共前缀桶过大直接跳过。
            ranked = sorted(
                ((len(bucket), gram, bucket) for gram, bucket in
                 ((gram, self.by_gram.get(gram)) for gram in grams)
                 if bucket is not None and len(bucket) <= GRAM_BUCKET_LIMIT),
                key=lambda item: (item[0], item[1]))
            for _, _, bucket in ranked[:8]:
                candidates.update(bucket)
        return candidates


class Merger:
    def __init__(self, database: Database, policy: Policy | None = None, *, formal: bool = True,
                 checkpoint: Callable[[str], None] = lambda stage: None,
                 publish_synthetic: bool = False, publish_real: bool = False):
        if publish_synthetic and publish_real:
            raise ValueError("公开合成与公开真实策略互斥")
        if formal and publish_synthetic:
            raise ValueError("正式链路不允许公开合成事实")
        if publish_real and not formal:
            raise ValueError("公开真实事实仅允许正式链路")
        self.database, self.policy, self.formal, self.checkpoint = database, policy or load_policy(), formal, checkpoint
        self.publish_synthetic = publish_synthetic
        self.publish_real = publish_real
        self._index: _FactIndex | None = None
        self._scholar_signature: tuple[int, int] | None = None
        self._scholar_catalog: list[tuple[int, str, str | None, frozenset[int]]] | None = None
        self._scholar_decisions: dict[tuple[str, str | None, tuple[int, ...]], tuple[list[int], list[dict]]] = {}

    def _reset_scholars(self) -> None:
        self._scholar_signature = None
        self._scholar_catalog = None
        self._scholar_decisions = {}

    def _load_scholars(self, db: Session) -> None:
        row = db.one("SELECT COUNT(*) AS n, COALESCE(MAX(id),0) AS m FROM sch_scholar")
        signature = (int(row["n"]), int(row["m"]))
        links = db.all("SELECT scholar_id,institution_id FROM sch_scholar_institution")
        institutions: dict[int, set[int]] = defaultdict(set)
        for link in links:
            institutions[link["scholar_id"]].add(link["institution_id"])
        scholars = db.all("SELECT id,name_norm,orcid FROM sch_scholar")
        self._scholar_catalog = [
            (int(item["id"]), item["name_norm"], item["orcid"], frozenset(institutions.get(item["id"], set())))
            for item in scholars
        ]
        self._scholar_decisions = {}
        self._scholar_signature = signature

    def _sync_scholars(self, db: Session) -> None:
        if self._scholar_catalog is None or self._scholar_signature is None:
            self._load_scholars(db)
            return
        row = db.one("SELECT COUNT(*) AS n, COALESCE(MAX(id),0) AS m FROM sch_scholar")
        if (int(row["n"]), int(row["m"])) != self._scholar_signature:
            self._load_scholars(db)

    def _ensure_index(self, db: Session) -> _FactIndex:
        signature = _FactIndex.db_signature(db)
        if self._index is None or self._index.signature != signature:
            self._index = _FactIndex.build(db)
        return self._index

    def apply(self, records: list[CleanedRecord], receipt: Receipt, *, expected_versions: dict[int, int] | None = None) -> MergeResult:
        """一次分片一事务；不同事件 ID 重放同分片也不重复写。"""
        if self.formal and any(r.synthetic for r in records):
            raise ValueError("合成记录禁止进入正式事实库")
        # 排除抓取时刻与运行标识，稳定绑定分片内容和指纹基线。
        batch_hash = digest([self.policy.fingerprint_version, [
            [r.source_id, r.external_id, r.source_version, content_fingerprint(r, self.policy)] for r in records]])
        shard_key = digest([receipt.task_id, receipt.shard_id])
        try:
            with self.database.transaction() as db:
                seen = db.one("SELECT after_value FROM sys_audit_log WHERE action='etl.receipt' AND object_type='etl_shard' AND object_id=?", (shard_key,))
                if seen:
                    saved = json.loads(seen["after_value"]) if isinstance(seen["after_value"], str) else seen["after_value"]
                    if saved["hash"] != batch_hash:
                        raise Conflict("同分片异内容")
                    return MergeResult.model_validate({**saved["result"], "replayed": True})
                if db.one("SELECT event_id FROM evt_consumed WHERE consumer_code='etl-merge' AND event_id=?", (receipt.event_id,)):
                    raise Conflict("eventId 被不同分片复用")
                result = MergeResult(input=len(records))
                if records:
                    self._ensure_index(db)
                    self._sync_scholars(db)
                    for record in records:
                        self._record(db, record, receipt, result, expected_versions or {})
                self.checkpoint("before_receipt")
                audit(db, receipt, "etl.receipt", "etl_shard", shard_key, None, {"hash": batch_hash, "result": result.model_dump()})
                for key in (receipt.event_id, shard_key):
                    db.execute("INSERT INTO evt_consumed (consumer_code,event_id,aggregate_version,completed_at) VALUES (?,?,?,?)", ("etl-merge", key, 1, now()))
                outcome = result
        except BaseException:
            # 事务回滚时内存候选一并丢弃，防止把未提交的成果用于下一次匹配。
            self._index = None
            self._reset_scholars()
            raise
        if self._index is not None:
            try:
                with self.database.transaction() as db:
                    self._index.signature = _FactIndex.db_signature(db)
            except BaseException:
                self._index = None
                self._reset_scholars()
                raise
        return outcome

    def _govern(self, db: Session, record: CleanedRecord, receipt: Receipt, reason: str, evidence: object, result: MergeResult) -> None:
        object_id = (identifier(record.source_id, record.external_id, record.source_version) if record.external_id
                     else identifier(record.source_id, None, record.source_version, content_fingerprint(record, self.policy)))
        item_id = identifier("governance", object_id, reason)
        if not db.one("SELECT id FROM gov_governance_item WHERE id=?", (item_id,)):
            db.execute("INSERT INTO gov_governance_item (id,kind,status,object_type,object_id,evidence_ref,decision_note,version) VALUES (?,?,?,?,?,?,?,?)",
                       (item_id, reason, "pending", "source_record", object_id, record.snapshot_key, json_text(evidence)[:1024], 1))
            audit(db, receipt, "etl.governance", "source_record", object_id, None,
                  {"record": record.model_dump(mode="json"), "reason": reason, "evidence": evidence}, result="pending")
        result.governance += 1

    def _authors(self, db: Session, record: CleanedRecord) -> tuple[list[Author], list[dict]]:
        if self._scholar_catalog is None:
            self._sync_scholars(db)
        catalog = self._scholar_catalog or []
        resolved, reviews = [], []
        for author in record.authors:
            cache_key = (author.name_norm, author.orcid, tuple(sorted(author.institution_ids)))
            cached = self._scholar_decisions.get(cache_key)
            if cached is None:
                author_matches: list[int] = []
                author_reviews: list[dict] = []
                for scholar_id, name_norm, orcid, institutions in catalog:
                    decision = disambiguate(Scholar(name_norm=author.name_norm, orcid=author.orcid, institutions=set(author.institution_ids)),
                                            Scholar(name_norm=name_norm, orcid=orcid, institutions=set(institutions)), self.policy)
                    if decision.action == "review":
                        author_reviews.append({"candidate": scholar_id, **decision.model_dump()})
                    if decision.action == "match":
                        author_matches.append(scholar_id)
                cached = (author_matches, author_reviews)
                self._scholar_decisions[cache_key] = cached
            matches, author_reviews = cached
            reviews.extend(author_reviews)
            if len(matches) > 1:
                reviews.append({"reason": "multiple_scholars", "candidates": matches})
            resolved.append(author.model_copy(update={"scholar_id": matches[0] if len(matches) == 1 else identifier("scholar", record.source_id, record.external_id, author.name_norm)}))
        return resolved, reviews

    def _record(self, db: Session, record: CleanedRecord, receipt: Receipt, result: MergeResult, expected: dict[int, int]) -> None:
        if (not record.external_id or record.output_type == "UNKNOWN" or record.fetched_at is None
                or (not record.title_norm and not record.doi_norm and not record.patent_no)):
            self._govern(db, record, receipt, "missing_identity", {}, result)
            return
        source_hash = content_fingerprint(record, self.policy)
        previous = db.one("SELECT * FROM out_source_record WHERE source_id=? AND external_id=? ORDER BY record_version DESC LIMIT 1", (record.source_id, record.external_id))
        if previous:
            if record.source_version < previous["record_version"]:
                raise Conflict("旧来源版本覆盖被拒绝")
            if record.source_version == previous["record_version"] and source_hash != previous["content_fingerprint"]:
                raise Conflict("同来源版本异内容")
        source_record_id = identifier(record.source_id, record.external_id, record.source_version)
        if not db.one("SELECT id FROM out_source_record WHERE id=?", (source_record_id,)):
            db.execute("INSERT INTO out_source_record (id,source_id,external_id,content_fingerprint,record_version,collected_at) VALUES (?,?,?,?,?,?)",
                       (source_record_id, record.source_id, record.external_id, source_hash, record.source_version, record.fetched_at.replace(tzinfo=None)))
        linked = db.one("SELECT s.output_id FROM out_output_source s JOIN out_source_ref r ON r.id=s.source_ref_id WHERE r.source_id=? AND r.external_id=?", (record.source_id, record.external_id))
        match_ids, reviews = [], []
        if self._index is None:
            self._index = self._ensure_index(db)
        for output_id in sorted(self._index.candidate_ids(record)):
            for candidate in self._index.snapshots.get(output_id, []):
                decision = compare(record, candidate, self.policy)
                if decision.action == "match":
                    match_ids.append(output_id)
                elif decision.action == "review":
                    reviews.append({"output_id": output_id, **decision.model_dump()})
        ids = set(match_ids)
        if linked:
            ids.add(linked["output_id"])
        if len(ids) > 1 or (reviews and not linked):
            self._govern(db, record, receipt, "duplicate_candidate", {"matches": sorted(ids), "reviews": reviews}, result)
            return
        authors, scholar_reviews = self._authors(db, record)
        if "ambiguous:institution" in record.warnings:
            scholar_reviews.append({"reason": "ambiguous_institution"})
        if scholar_reviews:
            self._govern(db, record, receipt, "scholar_candidate", scholar_reviews, result)
            return
        principals = [a for a in authors if name_normalize(a.original_name) == name_normalize(str(record.details.get("leaderName") or ""))]
        if record.output_type == "project" and len(principals) != 1:
            self._govern(db, record, receipt, "missing_principal", {}, result)
            return
        if record.output_type == "award" and not record.details.get("awardName"):
            self._govern(db, record, receipt, "missing_award_name", {}, result)
            return
        output_id = next(iter(ids)) if ids else identifier("output", record.source_id, record.external_id)
        existing = db.one("SELECT * FROM out_output WHERE id=?", (output_id,))
        if existing and (existing["deleted"] or existing["merged_into"] is not None):
            raise Conflict("已下架或已归并事实需先治理")
        if existing and existing["output_type"] != record.output_type:
            raise Conflict("来源变更成果类型需治理")
        if existing and output_id in expected and expected[output_id] != existing["version"]:
            raise Conflict("事实乐观锁版本冲突")
        before = state(db, output_id) if existing else None
        if before and (before["fingerprint_version"] != self.policy.fingerprint_version or before.get("fingerprint_fields") != self.policy.fingerprint_fields):
            raise Conflict("指纹基线版本不可混比")
        saved_records = [CleanedRecord.model_validate(r) for r in before["records"]] if before else []
        same = next((r for r in saved_records if r.source_id == record.source_id and r.external_id == record.external_id), None)
        if same and content_fingerprint(same, self.policy) == source_hash:
            db.execute("UPDATE out_source_ref SET collected_at=?,snapshot_key=?,attribution=? WHERE source_id=? AND external_id=?",
                       (record.fetched_at.replace(tzinfo=None), record.snapshot_key, record.attribution, record.source_id, record.external_id))
            result.unchanged += 1
            result.output_ids.append(output_id)
            return
        record = record.model_copy(update={"authors": authors})
        if same:
            saved_records = [record if (r.source_id, r.external_id) == (record.source_id, record.external_id) else r for r in saved_records]
        else:
            saved_records.append(record)
        all_fields = sorted({f for r in saved_records for f in r.fields if f != "UNCLASSIFIED"})
        primary = {r.primary_field for r in saved_records if r.primary_field}
        if len(primary) > 1:
            self._govern(db, record, receipt, "primary_field_conflict", sorted(primary), result)
            return
        after = {"fingerprint_version": self.policy.fingerprint_version, "fingerprint_fields": self.policy.fingerprint_fields,
                 "records": [r.model_dump(mode="json") for r in saved_records]}
        merged_hash = digest([self.policy.fingerprint_version, sorted(content_fingerprint(r, self.policy) for r in saved_records)])
        version = existing["version"] + 1 if existing else 1
        main = saved_records[0]  # 跨来源保留主记录标题，原来源更新替换对应记录。
        if self.publish_synthetic and not all(r.synthetic for r in saved_records):
            raise ValueError("公开合成事实要求全部来源记录为合成数据")
        if self.publish_real and any(r.synthetic for r in saved_records):
            raise ValueError("公开真实事实禁止包含合成记录")
        if self.publish_synthetic:
            public = int(all(r.synthetic for r in saved_records))
        elif self.publish_real:
            public = int(all(not r.synthetic for r in saved_records))
        else:
            public = 0
        values = (main.output_type, main.title, main.title_norm, main.related_year, main.related_month, main.related_date,
                  main.date_precision, merged_hash, int(any(r.synthetic for r in saved_records)), version)
        if existing:
            public_value = public if (self.publish_synthetic or self.publish_real) else existing["is_public"]
            changed = db.execute("UPDATE out_output SET output_type=?,title=?,title_norm=?,related_year=?,related_month=?,related_date=?,date_precision=?,content_hash=?,is_simulated=?,version=?,is_public=? WHERE id=? AND version=?",
                                 (*values, public_value, output_id, existing["version"]))
            if changed.rowcount != 1:
                raise Conflict("事实乐观锁版本冲突")
        else:
            db.execute("INSERT INTO out_output (output_type,title,title_norm,related_year,related_month,related_date,date_precision,content_hash,is_simulated,version,is_public,id) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)", (*values, public, output_id))
        self._relations(db, output_id, saved_records, all_fields, next(iter(primary), None))
        self.checkpoint("after_fact")
        audit(db, receipt, "etl.merge", "output", output_id, before, after)
        event = {"eventId": uuid4().hex, "eventType": "output.ingested", "occurredAt": datetime.now(timezone.utc).isoformat(),
                 "producer": "etl-merge", "traceId": receipt.trace_id, "version": 1,
                 "payload": {"outputId": str(output_id), "outputVersion": version, "type": record.output_type,
                             "scholarIds": sorted({str(a.scholar_id) for r in saved_records for a in r.authors}),
                             "sourceIds": sorted({str(r.source_id) for r in saved_records}), "change": "updated" if existing else "created"}}
        db.execute("INSERT INTO evt_outbox (event_id,aggregate_type,aggregate_id,aggregate_version,event_type,payload,created_at) VALUES (?,?,?,?,?,?,?)",
                   (event["eventId"], "output", str(output_id), version, event["eventType"], json_text(event), now()))
        self.checkpoint("after_outbox")
        if self._index is None:
            self._index = self._ensure_index(db)
        self._index.put(output_id, saved_records)
        result.updated += int(existing is not None)
        result.created += int(existing is None)
        result.output_ids.append(output_id)
        if "UNCLASSIFIED" in record.fields:
            self._govern(db, record, receipt, "unclassified", {"output_id": output_id}, result)
            result.governance -= 1
            result.notices += 1

    def _relations(self, db: Session, output_id: int, records: list[CleanedRecord], fields: list[str], primary: str | None) -> None:
        main = records[0]
        details = main.details
        # 子表只按当前成果替换，关联清理先于父行，整段处于同一事务。
        for row in db.all("SELECT id FROM out_output_author WHERE output_id=?", (output_id,)):
            db.execute("DELETE FROM out_output_author_institution WHERE author_id=?", (row["id"],))
        db.execute("DELETE FROM out_output_author WHERE output_id=?", (output_id,))
        seen = set()
        for record in records:
            for author in record.authors:
                sid = author.scholar_id
                if not db.one("SELECT id FROM sch_scholar WHERE id=?", (sid,)):
                    db.execute("INSERT INTO sch_scholar (id,display_name,name_norm,orcid) VALUES (?,?,?,?)", (sid, author.display_name, author.name_norm, author.orcid))
                    self._scholar_catalog = None
                    self._scholar_decisions = {}
                    self._scholar_signature = None
                aid = identifier(output_id, sid, author.author_role)
                if aid not in seen:
                    db.execute("INSERT INTO out_output_author (id,output_id,scholar_id,author_order,author_role) VALUES (?,?,?,?,?)",
                               (aid, output_id, sid, author.author_order, author.author_role))
                    seen.add(aid)
                for iid in author.institution_ids:
                    if not db.one("SELECT author_id FROM out_output_author_institution WHERE author_id=? AND institution_id=?", (aid, iid)):
                        db.execute("INSERT INTO out_output_author_institution (author_id,institution_id) VALUES (?,?)", (aid, iid))
            ref = identifier("source", record.source_id, record.external_id)
            if db.one("SELECT id FROM out_source_ref WHERE id=?", (ref,)):
                db.execute("UPDATE out_source_ref SET source_url=?,snapshot_key=?,attribution=?,collected_at=? WHERE id=?", (record.source_url, record.snapshot_key, record.attribution, record.fetched_at.replace(tzinfo=None), ref))
            else:
                db.execute("INSERT INTO out_source_ref (id,source_id,external_id,source_url,snapshot_key,attribution,collected_at) VALUES (?,?,?,?,?,?,?)",
                           (ref, record.source_id, record.external_id, record.source_url, record.snapshot_key, record.attribution, record.fetched_at.replace(tzinfo=None)))
            if not db.one("SELECT output_id FROM out_output_source WHERE output_id=? AND source_ref_id=?", (output_id, ref)):
                db.execute("INSERT INTO out_output_source (output_id,source_ref_id) VALUES (?,?)", (output_id, ref))
        db.execute("DELETE FROM out_output_field WHERE output_id=?", (output_id,))
        for code in fields:
            row = db.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?", (code, main.taxonomy_version))
            if row is None:
                raise Conflict("领域词典未发布到事实库")
            db.execute("INSERT INTO out_output_field (output_id,field_id,taxonomy_version,is_primary) VALUES (?,?,?,?)", (output_id, row["id"], main.taxonomy_version, int(code == primary)))
        if main.output_type == "award":
            db.execute("DELETE FROM out_award_recipient WHERE award_id=?", (output_id,))
        # 对扩展行做 UPDATE，避免破坏本域其他表指向成果扩展的外键。
        def extension(table: str, columns: tuple[str, ...], values: tuple) -> None:
            if db.one("SELECT output_id FROM " + table + " WHERE output_id=?", (output_id,)):
                db.execute("UPDATE " + table + " SET " + ",".join(c + "=?" for c in columns) + " WHERE output_id=?", (*values, output_id))
            else:
                db.execute("INSERT INTO " + table + " (output_id," + ",".join(columns) + ") VALUES (" + ",".join("?" for _ in range(len(columns) + 1)) + ")", (output_id, *values))
        if main.output_type == "paper":
            keywords = list(dict.fromkeys(k for r in records for k in r.keywords or [])) or None
            doi = next((r.doi_norm for r in records if r.doi_norm), None)
            extension("out_paper", ("doi", "venue", "abstract", "keywords", "citation_count"),
                      (doi, main.venue, main.abstract, json_text(keywords) if keywords else None, main.citation_count))
        elif main.output_type == "patent":
            extension("out_patent", ("patent_no", "applicants", "application_date", "grant_date", "legal_status"),
                      (main.patent_no, json_text([details["applicant"]]) if details.get("applicant") else None, details.get("filingDate"), details.get("grantDate"), main.legal_status))
        elif main.output_type == "project":
            principal = next(a for a in main.authors if name_normalize(a.original_name) == name_normalize(str(details["leaderName"])))
            extension("out_project", ("project_no", "principal_id", "institution_id", "category", "starts_on", "ends_on"),
                      (details.get("projectNo"), principal.scholar_id, main.institution_ids[0] if len(main.institution_ids) == 1 else None, details.get("category"), details.get("startDate"), details.get("endDate")))
        else:
            extension("out_award", ("award_name", "award_level", "institution_id"),
                      (details["awardName"], details.get("awardLevel"), main.institution_ids[0] if len(main.institution_ids) == 1 else None))
            recipients = set()
            for a in main.authors:
                if a.scholar_id not in recipients:
                    db.execute("INSERT INTO out_award_recipient (id,award_id,scholar_id,recipient_name) VALUES (?,?,?,?)",
                               (identifier(output_id, a.scholar_id), output_id, a.scholar_id, a.original_name))
                    recipients.add(a.scholar_id)
