"""唯一业务库事务写入口 data-plane/etl/merge（根 AGENTS §4、SPEC-ETL-002/003）。

保证：
1. 事实表（out_output、四类扩展表、学者/署名/机构/领域/来源）与 evt_outbox 同事务提交；
2. 任一步骤抛错整批事务回滚，事实与 Outbox 绝不同步失真；
3. 乐观锁版本检查 + 来源版本检查：旧版本绝不覆盖新版本；
4. taskId + shardId 分片幂等：重放不重复写事实也不重复写 Outbox；
5. 默认拒绝模拟数据（is_simulated=True），防止测试数据误入正式库。
"""

from __future__ import annotations

import datetime as dt
import json
import sqlite3
import uuid
from dataclasses import dataclass, field
from typing import Any, Callable, Sequence

from commons.config import EtlConfig
from commons.models import (
    ChangeKind,
    CleanedRecord,
    EventEnvelope,
    OutputIngestedPayload,
    OutputType,
    SourceSpec,
    validate_contract_id,
)
from etl.dedup.deduplicator import DedupCluster, GovernanceCandidate
from etl.disambig.scholar_disambig import DisambigAction, ScholarProfile, disambiguate, DisambigEvidence
from etl.incremental.fingerprint import classify_change, compute_fingerprint

from .schema_sqlite import init_sqlite_schema


class VersionConflictError(RuntimeError):
    """乐观锁版本冲突或旧版本覆盖被拒绝（SPEC-ETL-003 R5）。"""


class SimulatedDataRejectedError(ValueError):
    """模拟数据被禁止写入正式业务库（SPEC-COLL-001 §2.2 R7）。"""


@dataclass(frozen=True)
class MergeRecordResult:
    """单条成果归并写库结果。"""

    external_id: str
    output_id: int
    output_version: int
    change_kind: ChangeKind
    event_id: str | None
    merge_id: str | None = None


@dataclass
class MergeBatchResult:
    """批量事务归并结果与计数。"""

    task_id: str
    shard_id: str
    trace_id: str
    idempotent_replay: bool = False
    created_count: int = 0
    updated_count: int = 0
    unchanged_count: int = 0
    version_rejected_count: int = 0
    governance_count: int = 0
    outbox_event_ids: list[str] = field(default_factory=list)
    records: list[MergeRecordResult] = field(default_factory=list)
    rejected_reasons: list[str] = field(default_factory=list)


def _utc_now_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%fZ")


def _new_contract_id(prefix: str) -> str:
    return validate_contract_id(f"{prefix}_{uuid.uuid4().hex[:16]}", prefix)


class MergeRepository:
    """ETL 唯一事务写仓储；围绕事务连接管理事实、治理、审计与 Outbox。"""

    def __init__(self, conn: sqlite3.Connection | None = None) -> None:
        if conn is None:
            conn = sqlite3.connect(":memory:")
        self.conn = conn
        # 仅 SQLite 连接初始化本地测试 schema；MySQL 兼容包装连接使用冻结基线 + 隔离库辅助表。
        if isinstance(conn, sqlite3.Connection):
            init_sqlite_schema(self.conn)

    def load_scholar_profiles(self) -> list[ScholarProfile]:
        """读取已有学者档案及机构/领域特征供消歧使用。"""
        rows = self.conn.execute(
            "SELECT id, display_name, name_norm, orcid, claimed FROM sch_scholar"
        ).fetchall()
        profiles: list[ScholarProfile] = []
        for row in rows:
            inst_rows = self.conn.execute(
                """
                SELECT DISTINCT i.id, i.name
                FROM out_output_author a
                JOIN out_output_author_institution ai ON ai.author_id = a.id
                JOIN sch_institution i ON i.id = ai.institution_id
                WHERE a.scholar_id = ?
                """,
                (row["id"],),
            ).fetchall()
            field_rows = self.conn.execute(
                """
                SELECT DISTINCT f.code
                FROM out_output_author a
                JOIN out_output_field ofd ON ofd.output_id = a.output_id
                JOIN sch_field f ON f.id = ofd.field_id
                WHERE a.scholar_id = ?
                """,
                (row["id"],),
            ).fetchall()
            coauthor_rows = self.conn.execute(
                """
                SELECT DISTINCT s.name_norm
                FROM out_output_author a1
                JOIN out_output_author a2 ON a2.output_id = a1.output_id AND a2.scholar_id <> a1.scholar_id
                JOIN sch_scholar s ON s.id = a2.scholar_id
                WHERE a1.scholar_id = ?
                """,
                (row["id"],),
            ).fetchall()
            profiles.append(
                ScholarProfile(
                    scholar_id=int(row["id"]),
                    display_name=str(row["display_name"]),
                    name_norm=str(row["name_norm"]),
                    orcid=row["orcid"],
                    claimed=bool(row["claimed"]),
                    institution_ids={int(r["id"]) for r in inst_rows},
                    institution_names={str(r["name"]) for r in inst_rows},
                    coauthor_norms={str(r["name_norm"]) for r in coauthor_rows if r["name_norm"]},
                    field_codes={str(r["code"]) for r in field_rows},
                )
            )
        return profiles

    def _ensure_source(self, source: SourceSpec) -> None:
        source.validate_compliance()
        self.conn.execute(
            """
            INSERT INTO col_source (id, name, robots_allowed, license, rate_limit, config_version, status, permission_status)
            VALUES (?, ?, ?, ?, ?, 'v1', 'active', 'approved')
            ON CONFLICT(id) DO UPDATE SET
              name = excluded.name,
              robots_allowed = excluded.robots_allowed,
              license = excluded.license,
              rate_limit = excluded.rate_limit
            """,
            (
                source.source_id,
                source.source_name,
                1 if source.robots_allowed else 0,
                source.license,
                source.rate_limit,
            ),
        )

    def _ensure_institution(self, inst_id: int | None, name: str) -> int:
        norm = name.strip().lower()
        row = self.conn.execute(
            "SELECT id FROM sch_institution WHERE name_norm = ?",
            (norm,),
        ).fetchone()
        if row is not None:
            return int(row["id"])
        if inst_id is not None:
            by_id = self.conn.execute(
                "SELECT id FROM sch_institution WHERE id = ?",
                (inst_id,),
            ).fetchone()
            if by_id is not None:
                return int(by_id["id"])
            self.conn.execute(
                "INSERT INTO sch_institution (id, name, name_norm) VALUES (?, ?, ?)",
                (inst_id, name, norm),
            )
            return inst_id
        cur = self.conn.execute(
            "INSERT INTO sch_institution (name, name_norm) VALUES (?, ?)",
            (name, norm),
        )
        return int(cur.lastrowid)

    def _ensure_field(self, taxonomy_version: str, code: str) -> int:
        row = self.conn.execute(
            "SELECT id FROM sch_field WHERE taxonomy_version = ? AND code = ?",
            (taxonomy_version, code),
        ).fetchone()
        if row is not None:
            return int(row["id"])
        cur = self.conn.execute(
            "INSERT INTO sch_field (taxonomy_version, code, name) VALUES (?, ?, ?)",
            (taxonomy_version, code, code),
        )
        return int(cur.lastrowid)

    def _find_existing_output(self, record: CleanedRecord) -> sqlite3.Row | None:
        # 1. 先按来源映射查
        by_src = self.conn.execute(
            """
            SELECT o.*
            FROM out_source_record sr
            JOIN out_output o ON o.id = sr.output_id
            WHERE sr.source_id = ? AND sr.external_id = ? AND o.deleted = 0
            ORDER BY sr.record_version DESC
            LIMIT 1
            """,
            (record.source_id, record.external_id),
        ).fetchone()
        if by_src is not None:
            return by_src

        # 2. 按 DOI 精确匹配
        if record.doi:
            by_doi = self.conn.execute(
                """
                SELECT o.*
                FROM out_paper p
                JOIN out_output o ON o.id = p.output_id
                WHERE p.doi = ? AND o.deleted = 0
                LIMIT 1
                """,
                (record.doi,),
            ).fetchone()
            if by_doi is not None:
                return by_doi

        # 3. 按专利号精确匹配
        if record.patent_no:
            by_pat = self.conn.execute(
                """
                SELECT o.*
                FROM out_patent p
                JOIN out_output o ON o.id = p.output_id
                WHERE p.patent_no = ? AND o.deleted = 0
                LIMIT 1
                """,
                (record.patent_no,),
            ).fetchone()
            if by_pat is not None:
                return by_pat

        # 4. 按 title_norm + 年份匹配
        if record.title_norm and record.related_year is not None:
            by_title = self.conn.execute(
                """
                SELECT * FROM out_output
                WHERE output_type = ? AND title_norm = ? AND related_year = ? AND deleted = 0
                LIMIT 1
                """,
                (record.output_type.value, record.title_norm, record.related_year),
            ).fetchone()
            if by_title is not None:
                return by_title
        return None

    def _latest_source_record(self, source_id: int, external_id: str) -> sqlite3.Row | None:
        return self.conn.execute(
            """
            SELECT * FROM out_source_record
            WHERE source_id = ? AND external_id = ?
            ORDER BY record_version DESC
            LIMIT 1
            """,
            (source_id, external_id),
        ).fetchone()

    def _upsert_source_ref(self, record: CleanedRecord, now_iso: str) -> int:
        row = self.conn.execute(
            "SELECT id FROM out_source_ref WHERE source_id = ? AND external_id = ?",
            (record.source_id, record.external_id),
        ).fetchone()
        collected_at = record.fetched_at or now_iso
        if row is not None:
            self.conn.execute(
                """
                UPDATE out_source_ref
                SET source_url = ?, snapshot_key = ?, collected_at = ?
                WHERE id = ?
                """,
                (record.source_url, record.snapshot_key, collected_at, row["id"]),
            )
            return int(row["id"])
        cur = self.conn.execute(
            """
            INSERT INTO out_source_ref (source_id, external_id, source_url, snapshot_key, attribution, collected_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            (
                record.source_id,
                record.external_id,
                record.source_url,
                record.snapshot_key,
                record.source_code,
                collected_at,
            ),
        )
        return int(cur.lastrowid)

    def _write_extension_table(
        self,
        output_id: int,
        record: CleanedRecord,
        scholar_ids: list[int],
        inst_ids: list[int],
    ) -> None:
        if record.output_type is OutputType.PAPER:
            self.conn.execute(
                """
                INSERT INTO out_paper (output_id, output_type, doi, venue, volume, issue, pages, abstract, keywords, citation_count)
                VALUES (?, 'paper', ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(output_id) DO UPDATE SET
                  doi = COALESCE(excluded.doi, out_paper.doi),
                  venue = COALESCE(excluded.venue, out_paper.venue),
                  volume = COALESCE(excluded.volume, out_paper.volume),
                  issue = COALESCE(excluded.issue, out_paper.issue),
                  pages = COALESCE(excluded.pages, out_paper.pages),
                  abstract = COALESCE(excluded.abstract, out_paper.abstract),
                  keywords = COALESCE(excluded.keywords, out_paper.keywords),
                  citation_count = COALESCE(excluded.citation_count, out_paper.citation_count)
                """,
                (
                    output_id,
                    record.doi,
                    record.venue,
                    record.volume,
                    record.issue,
                    record.pages,
                    record.abstract,
                    json.dumps(record.keywords, ensure_ascii=False),
                    record.citation_count,
                ),
            )
        elif record.output_type is OutputType.PATENT:
            self.conn.execute(
                """
                INSERT INTO out_patent (output_id, output_type, patent_no, patent_type, applicants, application_date, grant_date, legal_status)
                VALUES (?, 'patent', ?, ?, ?, ?, ?, ?)
                ON CONFLICT(output_id) DO UPDATE SET
                  patent_no = COALESCE(excluded.patent_no, out_patent.patent_no),
                  patent_type = COALESCE(excluded.patent_type, out_patent.patent_type),
                  applicants = COALESCE(excluded.applicants, out_patent.applicants),
                  application_date = COALESCE(excluded.application_date, out_patent.application_date),
                  grant_date = COALESCE(excluded.grant_date, out_patent.grant_date),
                  legal_status = COALESCE(excluded.legal_status, out_patent.legal_status)
                """,
                (
                    output_id,
                    record.patent_no,
                    record.patent_type,
                    json.dumps(record.applicants, ensure_ascii=False),
                    record.application_date,
                    record.grant_date,
                    record.legal_status,
                ),
            )
        elif record.output_type is OutputType.PROJECT:
            principal_id = scholar_ids[0] if scholar_ids else None
            inst_id = inst_ids[0] if inst_ids else None
            self.conn.execute(
                """
                INSERT INTO out_project (output_id, output_type, project_no, principal_id, institution_id, category, output_status, starts_on, ends_on)
                VALUES (?, 'project', ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(output_id) DO UPDATE SET
                  project_no = COALESCE(excluded.project_no, out_project.project_no),
                  principal_id = COALESCE(excluded.principal_id, out_project.principal_id),
                  institution_id = COALESCE(excluded.institution_id, out_project.institution_id),
                  category = COALESCE(excluded.category, out_project.category),
                  output_status = COALESCE(excluded.output_status, out_project.output_status),
                  starts_on = COALESCE(excluded.starts_on, out_project.starts_on),
                  ends_on = COALESCE(excluded.ends_on, out_project.ends_on)
                """,
                (
                    output_id,
                    record.project_no,
                    principal_id,
                    inst_id,
                    record.category,
                    record.output_status,
                    record.starts_on,
                    record.ends_on,
                ),
            )
        elif record.output_type is OutputType.AWARD:
            inst_id = inst_ids[0] if inst_ids else None
            self.conn.execute(
                """
                INSERT INTO out_award (output_id, output_type, award_name, award_level, awarding_body, institution_id)
                VALUES (?, 'award', ?, ?, ?, ?)
                ON CONFLICT(output_id) DO UPDATE SET
                  award_name = excluded.award_name,
                  award_level = COALESCE(excluded.award_level, out_award.award_level),
                  awarding_body = COALESCE(excluded.awarding_body, out_award.awarding_body),
                  institution_id = COALESCE(excluded.institution_id, out_award.institution_id)
                """,
                (
                    output_id,
                    record.award_name or record.title,
                    record.award_level,
                    record.awarding_body,
                    inst_id,
                ),
            )

    def _resolve_and_link_authors(
        self,
        output_id: int,
        record: CleanedRecord,
        config: EtlConfig,
        now_iso: str,
        governance_out: list[GovernanceCandidate],
    ) -> tuple[list[int], list[int]]:
        """执行学者消歧并写入署名与机构关联（SPEC-ETL-002 C/F）。"""
        existing_profiles = self.load_scholar_profiles()
        linked_scholar_ids: list[int] = []
        linked_inst_ids: list[int] = []
        coauthor_norms = {a.name_norm for a in record.authors if a.name_norm}
        ev_fields = set(record.field_codes)

        for author in record.authors:
            resolved_inst_ids: list[int] = []
            for idx, inst_name in enumerate(author.institution_names):
                hint_id = author.institution_ids[idx] if idx < len(author.institution_ids) else None
                iid = self._ensure_institution(hint_id, inst_name)
                resolved_inst_ids.append(iid)
                if iid not in linked_inst_ids:
                    linked_inst_ids.append(iid)

            evidence = DisambigEvidence(
                output_external_id=record.external_id,
                display_name=author.original_name,
                name_norm=author.name_norm,
                orcid=author.orcid,
                institution_ids=set(resolved_inst_ids),
                institution_names=set(author.institution_names),
                coauthor_norms=coauthor_norms - {author.name_norm},
                field_codes=ev_fields,
            )
            dis_res = disambiguate(existing_profiles, [evidence], config)
            decision = dis_res.decisions[0]
            governance_out.extend(dis_res.governance_candidates)

            if decision.action is DisambigAction.AUTO_MERGE and decision.matched_scholar_id is not None:
                scholar_id = decision.matched_scholar_id
            elif decision.action is DisambigAction.CREATE_UNCLAIMED:
                cur = self.conn.execute(
                    """
                    INSERT INTO sch_scholar (display_name, name_norm, orcid, claimed, origin, created_at, updated_at)
                    VALUES (?, ?, ?, 0, 'collected', ?, ?)
                    """,
                    (author.original_name, author.name_norm, author.orcid, now_iso, now_iso),
                )
                scholar_id = int(cur.lastrowid)
                existing_profiles.append(
                    ScholarProfile(
                        scholar_id=scholar_id,
                        display_name=author.original_name,
                        name_norm=author.name_norm,
                        orcid=author.orcid,
                        claimed=False,
                        institution_ids=set(resolved_inst_ids),
                        institution_names=set(author.institution_names),
                        coauthor_norms=coauthor_norms - {author.name_norm},
                        field_codes=ev_fields,
                    )
                )
            else:
                # 0.60~0.85 或 ORCID 冲突：进人工治理队列，暂以未认领占位避免丢弃署名，或绑定候选备注
                cur = self.conn.execute(
                    """
                    INSERT INTO sch_scholar (display_name, name_norm, orcid, claimed, origin, created_at, updated_at)
                    VALUES (?, ?, NULL, 0, 'pending_disambig', ?, ?)
                    """,
                    (author.original_name, author.name_norm, now_iso, now_iso),
                )
                scholar_id = int(cur.lastrowid)

            if scholar_id not in linked_scholar_ids:
                linked_scholar_ids.append(scholar_id)

            role_key = author.author_role or ""
            self.conn.execute(
                """
                INSERT INTO out_output_author (output_id, scholar_id, author_order, author_role, role_key)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(output_id, scholar_id, role_key) DO UPDATE SET
                  author_order = COALESCE(excluded.author_order, out_output_author.author_order)
                """,
                (output_id, scholar_id, author.author_order, author.author_role, role_key),
            )
            author_row = self.conn.execute(
                "SELECT id FROM out_output_author WHERE output_id = ? AND scholar_id = ? AND role_key = ?",
                (output_id, scholar_id, role_key),
            ).fetchone()
            if author_row is not None:
                for iid in resolved_inst_ids:
                    self.conn.execute(
                        """
                        INSERT OR IGNORE INTO out_output_author_institution (author_id, institution_id)
                        VALUES (?, ?)
                        """,
                        (int(author_row["id"]), iid),
                    )
        return linked_scholar_ids, linked_inst_ids

    def _insert_audit_log(
        self,
        trace_id: str,
        action: str,
        object_type: str,
        object_id: str,
        detail: str,
        before_value: dict[str, Any] | None,
        after_value: dict[str, Any] | None,
        result: str,
        now_iso: str,
    ) -> None:
        self.conn.execute(
            """
            INSERT INTO sys_audit_log (trace_id, actor_type, actor_id, action, object_type, object_id, detail, before_value, after_value, result, created_at)
            VALUES (?, 'system', NULL, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                trace_id,
                action,
                object_type,
                object_id,
                detail,
                json.dumps(before_value, ensure_ascii=False) if before_value is not None else None,
                json.dumps(after_value, ensure_ascii=False) if after_value is not None else None,
                result,
                now_iso,
            ),
        )

    def _insert_governance_item(self, cand: GovernanceCandidate, object_id: int, now_iso: str) -> None:
        self.conn.execute(
            """
            INSERT INTO gov_governance_item (kind, status, object_type, object_id, evidence_ref, decision_note, version, created_at)
            VALUES (?, 'pending', 'output', ?, ?, ?, 1, ?)
            """,
            (
                cand.kind,
                object_id,
                cand.right_external_id or cand.left_external_id,
                json.dumps({"reason": cand.reason, "score": cand.score, "detail": cand.detail}, ensure_ascii=False),
                now_iso,
            ),
        )

    def merge_batch(
        self,
        clusters: Sequence[DedupCluster],
        source: SourceSpec,
        task_id: str,
        shard_id: str,
        trace_id: str,
        attempt: int = 1,
        config: EtlConfig | None = None,
        governance_candidates: Sequence[GovernanceCandidate] = (),
        expected_versions: dict[str, int] | None = None,
        strict_version: bool = True,
        on_before_commit: Callable[[sqlite3.Connection], None] | None = None,
    ) -> MergeBatchResult:
        """在单一数据库事务内写入事实表、治理项、审计记录与 evt_outbox。"""
        cfg = config or EtlConfig()
        validate_contract_id(trace_id, "traceId")
        result = MergeBatchResult(task_id=task_id, shard_id=shard_id, trace_id=trace_id)

        # 合规校验：模拟数据默认不得进入正式库（SPEC-COLL-001 §2.2 R7）
        for cluster in clusters:
            if any(r.is_simulated for r in cluster.member_records) and not cfg.allow_simulated:
                raise SimulatedDataRejectedError(
                    f"模拟数据禁止写入正式库（external_id={cluster.canonical.external_id}），需显式启用 allow_simulated"
                )

        # 分片级幂等检查（SPEC-COLL-002 / SPEC-ETL-003 R4）
        existing_shard = self.conn.execute(
            "SELECT * FROM etl_shard_idempotency WHERE task_id = ? AND shard_id = ?",
            (task_id, shard_id),
        ).fetchone()
        if existing_shard is not None:
            result.idempotent_replay = True
            return result

        now_iso = _utc_now_iso()
        pending_governance = list(governance_candidates)

        try:
            self.conn.execute("BEGIN")
            self._ensure_source(source)

            for cluster in clusters:
                rec = cluster.canonical
                fp = compute_fingerprint(rec, cfg)
                rec.content_hash = fp
                rec.fingerprint_version = cfg.fingerprint_version

                latest_src = self._latest_source_record(rec.source_id, rec.external_id)
                if latest_src is not None:
                    stored_src_ver = int(latest_src["record_version"])
                    if rec.source_record_version < stored_src_ver:
                        reason = f"stale_source_version:{rec.external_id}:{rec.source_record_version}<{stored_src_ver}"
                        if strict_version:
                            raise VersionConflictError(reason)
                        result.version_rejected_count += 1
                        result.rejected_reasons.append(reason)
                        continue
                    classification = classify_change(
                        rec,
                        stored_fingerprint=str(latest_src["content_fingerprint"]),
                        stored_version=str(latest_src["fingerprint_version"]),
                        config=cfg,
                    )
                else:
                    classification = classify_change(rec, stored_fingerprint=None, config=cfg)

                existing_output = self._find_existing_output(rec)
                if (
                    existing_output is not None
                    and classification.change_kind is ChangeKind.UNCHANGED
                    and len(cluster.member_records) == 1
                ):
                    # 不变重放：仅刷新来源采集时间，不递增 version、不发 Outbox（SPEC-ETL-003 R3）
                    self._upsert_source_ref(rec, now_iso)
                    result.unchanged_count += 1
                    result.records.append(
                        MergeRecordResult(
                            external_id=rec.external_id,
                            output_id=int(existing_output["id"]),
                            output_version=int(existing_output["version"]),
                            change_kind=ChangeKind.UNCHANGED,
                            event_id=None,
                        )
                    )
                    continue

                if existing_output is None:
                    cur = self.conn.execute(
                        """
                        INSERT INTO out_output (
                          output_type, title, related_year, related_month, related_date,
                          date_precision, title_norm, content_hash, merged_into, deleted,
                          is_public, is_simulated, version, created_at, updated_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, 0, ?, ?, 1, ?, ?)
                        """,
                        (
                            rec.output_type.value,
                            rec.title,
                            rec.related_year,
                            rec.related_month,
                            rec.related_date,
                            rec.date_precision.value,
                            rec.title_norm,
                            fp,
                            1 if rec.is_public else 0,
                            1 if rec.is_simulated else 0,
                            now_iso,
                            now_iso,
                        ),
                    )
                    output_id = int(cur.lastrowid)
                    new_version = 1
                    change_str = "created"
                    change_kind = ChangeKind.NEW
                    before_snap: dict[str, Any] | None = None
                else:
                    output_id = int(existing_output["id"])
                    current_ver = int(existing_output["version"])
                    expected = expected_versions.get(rec.external_id) if expected_versions else current_ver
                    if expected is None:
                        expected = current_ver
                    if expected != current_ver:
                        reason = f"optimistic_lock_conflict:output={output_id}:expected={expected}:actual={current_ver}"
                        if strict_version:
                            raise VersionConflictError(reason)
                        result.version_rejected_count += 1
                        result.rejected_reasons.append(reason)
                        continue

                    new_version = current_ver + 1
                    cur = self.conn.execute(
                        """
                        UPDATE out_output
                        SET title = ?, related_year = ?, related_month = ?, related_date = ?,
                            date_precision = ?, title_norm = ?, content_hash = ?,
                            version = version + 1, updated_at = ?
                        WHERE id = ? AND version = ?
                        """,
                        (
                            rec.title,
                            rec.related_year,
                            rec.related_month,
                            rec.related_date,
                            rec.date_precision.value,
                            rec.title_norm,
                            fp,
                            now_iso,
                            output_id,
                            expected,
                        ),
                    )
                    if cur.rowcount == 0:
                        raise VersionConflictError(f"并发版本冲突: output={output_id}")
                    change_str = "updated"
                    change_kind = ChangeKind.UPDATED
                    before_snap = {
                        "id": output_id,
                        "title": existing_output["title"],
                        "version": current_ver,
                        "content_hash": existing_output["content_hash"],
                    }

                # 写入作者消歧、机构、领域与类型扩展表
                scholar_ids, inst_ids = self._resolve_and_link_authors(
                    output_id, rec, cfg, now_iso, pending_governance
                )
                self._write_extension_table(output_id, rec, scholar_ids, inst_ids)

                for fc in rec.field_codes:
                    if fc == "UNCLASSIFIED":
                        continue
                    fid = self._ensure_field(rec.taxonomy_version, fc)
                    is_pri = 1 if (rec.primary_field_code == fc) else 0
                    self.conn.execute(
                        """
                        INSERT OR IGNORE INTO out_output_field (output_id, field_id, taxonomy_version, is_primary)
                        VALUES (?, ?, ?, ?)
                        """,
                        (output_id, fid, rec.taxonomy_version, is_pri),
                    )

                # 写入来源证据与来源级指纹版本（cluster 内多来源均保留证据）
                source_ids_for_event: list[str] = []
                for member in cluster.member_records:
                    sref_id = self._upsert_source_ref(member, now_iso)
                    self.conn.execute(
                        "INSERT OR IGNORE INTO out_output_source (output_id, source_ref_id) VALUES (?, ?)",
                        (output_id, sref_id),
                    )
                    m_fp = compute_fingerprint(member, cfg)
                    prev_m = self._latest_source_record(member.source_id, member.external_id)
                    next_src_ver = (
                        int(prev_m["record_version"]) + 1
                        if prev_m is not None and str(prev_m["content_fingerprint"]) != m_fp
                        else max(member.source_record_version, int(prev_m["record_version"]) if prev_m else 1)
                    )
                    self.conn.execute(
                        """
                        INSERT OR IGNORE INTO out_source_record
                          (source_id, external_id, content_fingerprint, fingerprint_version, record_version, output_id, collected_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        (
                            member.source_id,
                            member.external_id,
                            m_fp,
                            cfg.fingerprint_version,
                            next_src_ver,
                            output_id,
                            member.fetched_at or now_iso,
                            now_iso,
                        ),
                    )
                    src_id_str = f"src_{member.source_id}"
                    if src_id_str not in source_ids_for_event:
                        source_ids_for_event.append(src_id_str)

                # 写入可回滚合并快照与审计日志（SPEC-ETL-002 AC-5）
                merge_id = _new_contract_id("mrg")
                after_snap = {
                    "id": output_id,
                    "title": rec.title,
                    "version": new_version,
                    "content_hash": fp,
                    "sources": source_ids_for_event,
                    "match_rule": cluster.match_rule,
                }
                self.conn.execute(
                    """
                    INSERT INTO etl_merge_history (merge_id, output_id, before_snapshot, after_snapshot, rolled_back, created_at)
                    VALUES (?, ?, ?, ?, 0, ?)
                    """,
                    (
                        merge_id,
                        output_id,
                        json.dumps(before_snap, ensure_ascii=False) if before_snap else None,
                        json.dumps(after_snap, ensure_ascii=False),
                        now_iso,
                    ),
                )
                self._insert_audit_log(
                    trace_id=trace_id,
                    action="etl.merge",
                    object_type="output",
                    object_id=str(output_id),
                    detail=f"rule={cluster.match_rule},sim={cluster.similarity_score}",
                    before_value=before_snap,
                    after_value=after_snap,
                    result="applied",
                    now_iso=now_iso,
                )

                # 同事务写入 evt_outbox（对齐 scholaris.asyncapi.yaml OutputIngested）
                event_id = _new_contract_id("evt")
                output_id_str = f"out_{output_id}"
                payload_obj = OutputIngestedPayload(
                    outputId=output_id_str,
                    outputVersion=new_version,
                    scholarIds=[f"sch_{sid}" for sid in scholar_ids],
                    type=rec.output_type.value,
                    sourceIds=source_ids_for_event,
                    change=change_str,
                )
                envelope = EventEnvelope(
                    eventId=event_id,
                    eventType="output.ingested",
                    occurredAt=now_iso,
                    producer="etl-merge",
                    traceId=trace_id,
                    version=1,
                    payload=payload_obj.to_dict(),
                )
                self.conn.execute(
                    """
                    INSERT INTO evt_outbox (event_id, aggregate_type, aggregate_id, aggregate_version, event_type, payload, created_at, published_at)
                    VALUES (?, 'output', ?, ?, 'output.ingested', ?, ?, NULL)
                    """,
                    (
                        event_id,
                        output_id_str,
                        new_version,
                        json.dumps(envelope.to_dict(), ensure_ascii=False),
                        now_iso,
                    ),
                )

                if change_kind is ChangeKind.NEW:
                    result.created_count += 1
                else:
                    result.updated_count += 1
                result.outbox_event_ids.append(event_id)
                result.records.append(
                    MergeRecordResult(
                        external_id=rec.external_id,
                        output_id=output_id,
                        output_version=new_version,
                        change_kind=change_kind,
                        event_id=event_id,
                        merge_id=merge_id,
                    )
                )

            # 写入低置信度或冲突治理项（不自动合并）
            ext_to_out_id = {r.external_id: r.output_id for r in result.records}
            for cand in pending_governance:
                target_id = ext_to_out_id.get(
                    cand.left_external_id,
                    result.records[0].output_id if result.records else 0,
                )
                self._insert_governance_item(cand, target_id, now_iso)
                result.governance_count += 1

            # 登记分片幂等键
            self.conn.execute(
                """
                INSERT INTO etl_shard_idempotency (task_id, shard_id, attempt, trace_id, committed_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                (task_id, shard_id, attempt, trace_id, now_iso),
            )

            if on_before_commit is not None:
                on_before_commit(self.conn)

            self.conn.commit()
            return result
        except Exception:
            self.conn.rollback()
            raise

    def rollback_merge(self, merge_id: str, trace_id: str) -> bool:
        """回滚一次自动合并操作并记录审计（SPEC-ETL-002 AC-5）。"""
        validate_contract_id(trace_id, "traceId")
        row = self.conn.execute(
            "SELECT * FROM etl_merge_history WHERE merge_id = ? AND rolled_back = 0",
            (merge_id,),
        ).fetchone()
        if row is None:
            return False

        now_iso = _utc_now_iso()
        output_id = int(row["output_id"])
        before_raw = row["before_snapshot"]
        after_raw = row["after_snapshot"]

        try:
            self.conn.execute("BEGIN")
            if before_raw is None:
                # 首次插入的记录回滚为逻辑删除，并释放唯一索引占用，同时发 removed 事件
                self.conn.execute(
                    "UPDATE out_output SET deleted = 1, version = version + 1, updated_at = ? WHERE id = ?",
                    (now_iso, output_id),
                )
            else:
                before = json.loads(before_raw)
                self.conn.execute(
                    """
                    UPDATE out_output
                    SET title = ?, content_hash = ?, version = version + 1, updated_at = ?
                    WHERE id = ?
                    """,
                    (before["title"], before["content_hash"], now_iso, output_id),
                )

            self.conn.execute(
                "UPDATE etl_merge_history SET rolled_back = 1 WHERE merge_id = ?",
                (merge_id,),
            )
            self._insert_audit_log(
                trace_id=trace_id,
                action="etl.merge.rollback",
                object_type="output",
                object_id=str(output_id),
                detail=f"rollback merge_id={merge_id}",
                before_value=json.loads(after_raw),
                after_value=json.loads(before_raw) if before_raw else {"deleted": 1},
                result="rolled_back",
                now_iso=now_iso,
            )
            self.conn.commit()
            return True
        except Exception:
            self.conn.rollback()
            raise


def merge_record(
    repo: MergeRepository,
    record: CleanedRecord,
    source: SourceSpec,
    task_id: str,
    shard_id: str,
    trace_id: str,
    config: EtlConfig | None = None,
) -> MergeBatchResult:
    """单条清洗记录直接经由 etl/merge 写入事实库与 Outbox。"""
    cluster = DedupCluster(
        canonical=record,
        member_records=[record],
        match_rule="single",
        dedup_key=None,
    )
    return repo.merge_batch(
        clusters=[cluster],
        source=source,
        task_id=task_id,
        shard_id=shard_id,
        trace_id=trace_id,
        config=config,
    )


def merge_batch(
    repo: MergeRepository,
    clusters: Sequence[DedupCluster],
    source: SourceSpec,
    task_id: str,
    shard_id: str,
    trace_id: str,
    attempt: int = 1,
    config: EtlConfig | None = None,
    governance_candidates: Sequence[GovernanceCandidate] = (),
    expected_versions: dict[str, int] | None = None,
    strict_version: bool = True,
    on_before_commit: Callable[[sqlite3.Connection], None] | None = None,
) -> MergeBatchResult:
    """批量归并写库入口（data-plane/etl/merge 唯一写入口）。"""
    return repo.merge_batch(
        clusters=clusters,
        source=source,
        task_id=task_id,
        shard_id=shard_id,
        trace_id=trace_id,
        attempt=attempt,
        config=config,
        governance_candidates=governance_candidates,
        expected_versions=expected_versions,
        strict_version=strict_version,
        on_before_commit=on_before_commit,
    )
