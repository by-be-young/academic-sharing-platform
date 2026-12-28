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
from etl.merge.candidates import Candidates


class Conflict(ValueError):
    """旧版本、同版本异内容或幂等键复用；调用方应重读而非覆盖。"""


def json_text(value: object) -> str:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def identifier(*parts: object) -> int:
    return int(digest(parts)[:15], 16) + 1


def seed_field_catalog(database: Database, taxonomy_version: str, codes: list[str],
                       names: dict[str, str] | None = None) -> None:
    """批量入口通过归并域登记领域词典，避免数据面其他模块直写业务表。"""
    with database.transaction() as db:
        for code in codes:
            if db.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                      (code, taxonomy_version)) is not None:
                continue
            db.execute("INSERT INTO sch_field (id,code,name,taxonomy_version) VALUES (?,?,?,?)",
                       (identifier("field", taxonomy_version, code), code,
                        (names or {}).get(code, code), taxonomy_version))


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




class Merger:
    def __init__(self, database: Database, policy: Policy | None = None, *, formal: bool = True,
                 checkpoint: Callable[[str], None] = lambda stage: None,
                 publish_synthetic: bool = False, publish_real: bool = False,
                 strict_title_block: bool = False):
        if publish_synthetic and publish_real:
            raise ValueError("公开合成与公开真实策略互斥")
        if formal and publish_synthetic:
            raise ValueError("正式链路不允许公开合成事实")
        if publish_real and not formal:
            raise ValueError("公开真实事实仅允许正式链路")
        self.database, self.policy, self.formal, self.checkpoint = database, policy or load_policy(), formal, checkpoint
        self.publish_synthetic = publish_synthetic
        self.publish_real = publish_real
        self.strict_title_block = strict_title_block
        self._candidates: Candidates | None = None
        self._candidates_signature: tuple[int, int] | None = None
        self._scholar_signature: tuple[int, int] | None = None
        self._scholar_catalog: list[tuple[int, str, str | None, frozenset[int]]] | None = None
        self._scholar_ids: set[int] = set()
        self._scholar_decisions: dict[tuple[str, str | None, tuple[int, ...]], tuple[list[int], list[dict], list[int]]] = {}
        self._scholar_by_name: dict[str, list[tuple[int, str, str | None, frozenset[int]]]] | None = None
        self._scholar_by_orcid: dict[str, list[tuple[int, str, str | None, frozenset[int]]]] | None = None
        self._field_cache: dict[tuple[str, str], int] = {}

    def _reset_scholars(self) -> None:
        self._scholar_signature = None
        self._scholar_catalog = None
        self._scholar_ids = set()
        self._scholar_decisions = {}
        self._scholar_by_name = None
        self._scholar_by_orcid = None
        self._field_cache = {}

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
        self._scholar_ids = {item[0] for item in self._scholar_catalog}
        self._scholar_by_name = defaultdict(list)
        self._scholar_by_orcid = defaultdict(list)
        for item in self._scholar_catalog:
            self._index_scholar(item)
        self._scholar_decisions = {}
        self._scholar_signature = signature

    def _index_scholar(self, item: tuple[int, str, str | None, frozenset[int]]) -> None:
        if self._scholar_by_name is not None:
            self._scholar_by_name[item[1]].append(item)
        if self._scholar_by_orcid is not None and item[2]:
            self._scholar_by_orcid[item[2]].append(item)

    def _sync_scholars(self, db: Session) -> None:
        if self._scholar_catalog is None or self._scholar_signature is None:
            self._load_scholars(db)
            return
        row = db.one("SELECT COUNT(*) AS n, COALESCE(MAX(id),0) AS m FROM sch_scholar")
        if (int(row["n"]), int(row["m"])) != self._scholar_signature:
            self._load_scholars(db)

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
                try:
                    signature_row = db.one(
                        "SELECT COUNT(*) AS n, COALESCE(MAX(id),0) AS m FROM out_output WHERE deleted=0 AND merged_into IS NULL")
                    candidates_signature = (int(signature_row["n"]), int(signature_row["m"]))
                    if self._candidates is not None and self._candidates_signature == candidates_signature:
                        candidates = self._candidates
                    else:
                        candidates = Candidates(db, strict_title_block=self.strict_title_block)
                except ValueError as error:
                    raise Conflict(str(error)) from error
                if records:
                    self._sync_scholars(db)
                    self._field_cache = {
                        (row["code"], row["taxonomy_version"]): int(row["id"])
                        for row in db.all("SELECT id,code,taxonomy_version FROM sch_field")
                    }
                    for record in records:
                        self._record(db, record, receipt, result, expected_versions or {}, candidates)
                self.checkpoint("before_receipt")
                audit(db, receipt, "etl.receipt", "etl_shard", shard_key, None, {"hash": batch_hash, "result": result.model_dump()})
                for key in (receipt.event_id, shard_key):
                    db.execute("INSERT INTO evt_consumed (consumer_code,event_id,aggregate_version,completed_at) VALUES (?,?,?,?)", ("etl-merge", key, 1, now()))
                # 提交前的事实集合签名与内存候选保持一致，下一分片可直接增量复用。
                signature_row = db.one(
                    "SELECT COUNT(*) AS n, COALESCE(MAX(id),0) AS m FROM out_output WHERE deleted=0 AND merged_into IS NULL")
                self._candidates = candidates
                self._candidates_signature = (int(signature_row["n"]), int(signature_row["m"]))
                return result
        except BaseException:
            # 事务回滚时丢弃内存学者与候选缓存，防止使用未提交状态。
            self._reset_scholars()
            self._candidates = None
            self._candidates_signature = None
            raise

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

    def _queue(self, db: Session, record: CleanedRecord, receipt: Receipt, reason: str, evidence: object) -> None:
        """写入待人工处理队列但不阻断成果发布；用于不确定的学者候选对。"""
        object_id = (identifier(record.source_id, record.external_id, record.source_version) if record.external_id
                     else identifier(record.source_id, None, record.source_version, content_fingerprint(record, self.policy)))
        item_id = identifier("governance", object_id, reason)
        if not db.one("SELECT id FROM gov_governance_item WHERE id=?", (item_id,)):
            db.execute("INSERT INTO gov_governance_item (id,kind,status,object_type,object_id,evidence_ref,decision_note,version) VALUES (?,?,?,?,?,?,?,?)",
                       (item_id, reason, "pending", "source_record", object_id, record.snapshot_key, json_text(evidence)[:1024], 1))
            audit(db, receipt, "etl.governance", "source_record", object_id, None,
                  {"record": record.model_dump(mode="json"), "reason": reason, "evidence": evidence}, result="queued")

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
                exact_orcid: list[int] = []
                candidates: list[tuple[int, str, str | None, frozenset[int]]] = []
                seen_ids: set[int] = set()
                # 候选只取 ORCID 相同或姓名归一完全相同的档案，避免无关同名候选阻断海量真实数据。
                if author.orcid and self._scholar_by_orcid is not None:
                    for item in self._scholar_by_orcid.get(author.orcid, ()):
                        if item[0] not in seen_ids:
                            seen_ids.add(item[0]); candidates.append(item)
                if self._scholar_by_name is not None:
                    for item in self._scholar_by_name.get(author.name_norm, ()):
                        if item[0] not in seen_ids:
                            seen_ids.add(item[0]); candidates.append(item)
                for scholar_id, name_norm, orcid, institutions in candidates:
                    decision = disambiguate(Scholar(name_norm=author.name_norm, orcid=author.orcid, institutions=set(author.institution_ids)),
                                            Scholar(name_norm=name_norm, orcid=orcid, institutions=set(institutions)), self.policy)
                    if decision.action == "review":
                        author_reviews.append({"candidate": scholar_id, **decision.model_dump()})
                    if decision.action == "match":
                        author_matches.append(scholar_id)
                    if author.orcid and orcid == author.orcid:
                        exact_orcid.append(scholar_id)
                cached = (author_matches, author_reviews, exact_orcid)
                self._scholar_decisions[cache_key] = cached
            matches, author_reviews, exact_orcid = cached
            reviews.extend(author_reviews)
            if len(matches) > 1:
                reviews.append({"reason": "multiple_scholars", "candidates": matches})
            if exact_orcid:
                scholar_id = exact_orcid[0]
            elif author_reviews:
                # 不确定候选对进入人工审核队列但不阻断成果发布；作者挂到未认领新档案，绝不自动合并。
                scholar_id = (identifier("scholar", "orcid", author.orcid) if author.orcid
                              else identifier("scholar", record.source_id, record.external_id, author.name_norm))
            elif len(matches) == 1:
                scholar_id = matches[0]
            else:
                scholar_id = (identifier("scholar", "orcid", author.orcid) if author.orcid
                              else identifier("scholar", record.source_id, record.external_id, author.name_norm))
            resolved.append(author.model_copy(update={"scholar_id": scholar_id}))
        return resolved, reviews

    def _record(self, db: Session, record: CleanedRecord, receipt: Receipt, result: MergeResult, expected: dict[int, int], candidates: Candidates) -> None:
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
        # 同一来源版本唯一；无历史或更高版本时直接插入，避免每条新记录多一次 SQL 查询。
        if previous is None or record.source_version > previous["record_version"]:
            db.execute("INSERT INTO out_source_record (id,source_id,external_id,content_fingerprint,record_version,collected_at) VALUES (?,?,?,?,?,?)",
                       (source_record_id, record.source_id, record.external_id, source_hash, record.source_version, record.fetched_at.replace(tzinfo=None)))
        linked = (db.one("SELECT s.output_id FROM out_output_source s JOIN out_source_ref r ON r.id=s.source_ref_id WHERE r.source_id=? AND r.external_id=?", (record.source_id, record.external_id))
                  if previous is not None else None)
        match_ids, reviews = [], []
        for candidate_id, saved in candidates.find(record, self.policy):
            decision = compare(record, saved, self.policy)
            if decision.action == "match":
                match_ids.append(candidate_id)
            elif decision.action == "review":
                reviews.append({"output_id": candidate_id, **decision.model_dump()})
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
            # 学者候选对不自动合并、也不阻断成果发布：先以未认领新档案署名并写入人工审核队列。
            self._queue(db, record, receipt, "scholar_candidate", scholar_reviews)
            result.notices += 1
        principals = [a for a in authors if name_normalize(a.original_name) == name_normalize(str(record.details.get("leaderName") or ""))]
        if record.output_type == "project" and len(principals) != 1:
            self._govern(db, record, receipt, "missing_principal", {}, result)
            return
        if record.output_type == "award" and not record.details.get("awardName"):
            self._govern(db, record, receipt, "missing_award_name", {}, result)
            return
        output_id = next(iter(ids)) if ids else identifier("output", record.source_id, record.external_id)
        # 全新来源记录且无任何候选/既有来源关联时，成果主键必为新值，省去一次主表查询。
        if ids or linked or previous is not None:
            existing = db.one("SELECT * FROM out_output WHERE id=?", (output_id,))
        else:
            existing = None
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
        self._relations(db, output_id, saved_records, all_fields, next(iter(primary), None), is_new=existing is None)
        candidates.put(output_id, saved_records)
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
        result.updated += int(existing is not None)
        result.created += int(existing is None)
        result.output_ids.append(output_id)
        if "UNCLASSIFIED" in record.fields:
            self._govern(db, record, receipt, "unclassified", {"output_id": output_id}, result)
            result.governance -= 1
            result.notices += 1

    def _relations(self, db: Session, output_id: int, records: list[CleanedRecord], fields: list[str], primary: str | None, *, is_new: bool = False) -> None:
        main = records[0]
        details = main.details
        # 子表只按当前成果替换，关联清理先于父行，整段处于同一事务。
        if not is_new:
            for row in db.all("SELECT id FROM out_output_author WHERE output_id=?", (output_id,)):
                db.execute("DELETE FROM out_output_author_institution WHERE author_id=?", (row["id"],))
            db.execute("DELETE FROM out_output_author WHERE output_id=?", (output_id,))
        seen = set()
        inserted_institutions: set[tuple[int, int]] = set()
        for record in records:
            for author in record.authors:
                sid = author.scholar_id
                # 内存学者目录启动时已加载全量，且每新增一位立即登记；未命中即可安全插入。
                if sid not in self._scholar_ids:
                    db.execute("INSERT INTO sch_scholar (id,display_name,name_norm,orcid) VALUES (?,?,?,?)", (sid, author.display_name, author.name_norm, author.orcid))
                    self._scholar_ids.add(sid)
                    scholar_item = (sid, author.name_norm, author.orcid, frozenset(author.institution_ids))
                    if self._scholar_catalog is not None:
                        self._scholar_catalog.append(scholar_item)
                    self._index_scholar(scholar_item)
                    # 新学者不可能已有机构关系；同机构去重后直接插入。
                    for iid in set(author.institution_ids):
                        db.execute("INSERT INTO sch_scholar_institution (scholar_id,institution_id) VALUES (?,?)", (sid, iid))
                    if self._scholar_signature is not None:
                        self._scholar_signature = (self._scholar_signature[0] + 1, max(self._scholar_signature[1], sid))
                    self._scholar_decisions = {}
                else:
                    self._scholar_ids.add(sid)
                aid = identifier(output_id, sid, author.author_role)
                if aid not in seen:
                    db.execute("INSERT INTO out_output_author (id,output_id,scholar_id,author_order,author_role) VALUES (?,?,?,?,?)",
                               (aid, output_id, sid, author.author_order, author.author_role))
                    seen.add(aid)
                for iid in set(author.institution_ids):
                    pair = (aid, iid)
                    if pair not in inserted_institutions:
                        db.execute("INSERT INTO out_output_author_institution (author_id,institution_id) VALUES (?,?)", (aid, iid))
                        inserted_institutions.add(pair)
            ref = identifier("source", record.source_id, record.external_id)
            if is_new:
                db.execute("INSERT INTO out_source_ref (id,source_id,external_id,source_url,snapshot_key,attribution,collected_at) VALUES (?,?,?,?,?,?,?)",
                           (ref, record.source_id, record.external_id, record.source_url, record.snapshot_key, record.attribution, record.fetched_at.replace(tzinfo=None)))
            elif db.one("SELECT id FROM out_source_ref WHERE id=?", (ref,)):
                db.execute("UPDATE out_source_ref SET source_url=?,snapshot_key=?,attribution=?,collected_at=? WHERE id=?", (record.source_url, record.snapshot_key, record.attribution, record.fetched_at.replace(tzinfo=None), ref))
            else:
                db.execute("INSERT INTO out_source_ref (id,source_id,external_id,source_url,snapshot_key,attribution,collected_at) VALUES (?,?,?,?,?,?,?)",
                           (ref, record.source_id, record.external_id, record.source_url, record.snapshot_key, record.attribution, record.fetched_at.replace(tzinfo=None)))
            if is_new or not db.one("SELECT output_id FROM out_output_source WHERE output_id=? AND source_ref_id=?", (output_id, ref)):
                db.execute("INSERT INTO out_output_source (output_id,source_ref_id) VALUES (?,?)", (output_id, ref))
        if not is_new:
            db.execute("DELETE FROM out_output_field WHERE output_id=?", (output_id,))
        for code in fields:
            field_id = self._field_cache.get((code, main.taxonomy_version))
            if field_id is None:
                row = db.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?", (code, main.taxonomy_version))
                if row is None:
                    raise Conflict("领域词典未发布到事实库")
                field_id = int(row["id"])
                self._field_cache[(code, main.taxonomy_version)] = field_id
            db.execute("INSERT INTO out_output_field (output_id,field_id,taxonomy_version,is_primary) VALUES (?,?,?,?)", (output_id, field_id, main.taxonomy_version, int(code == primary)))
        if main.output_type == "award" and not is_new:
            db.execute("DELETE FROM out_award_recipient WHERE award_id=?", (output_id,))
        # 对扩展行做 UPDATE，避免破坏本域其他表指向成果扩展的外键。
        def extension(table: str, columns: tuple[str, ...], values: tuple) -> None:
            if not is_new and db.one("SELECT output_id FROM " + table + " WHERE output_id=?", (output_id,)):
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
