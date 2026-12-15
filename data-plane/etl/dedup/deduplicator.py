"""成果两级去重与多值归并纯函数实现（SPEC-ETL-002 §2.2 A/B/G）。

规则：
1. 精确去重按主键优先级：DOI -> 专利号（公开号） -> (title_norm + 发表年份 + 第一作者 name_norm)；
   三者均缺失时，不参与自动去重，直接分流至人工治理队列。
2. 模糊去重通过 title_norm 候选召回 + Jaro-Winkler 相似度 + 年份差 <= fuzzy_max_year_diff：
   - >= fuzzy_dedup_threshold（默认 0.92）自动合并；
   - [fuzzy_review_threshold, fuzzy_dedup_threshold)（默认 0.88~0.92）进治理队列，不自动合并。
3. 合并后多值字段（机构、领域、关键词、来源）取并集去重；主领域冲突时进人工队列，不取默认首项。
"""

from __future__ import annotations

import hashlib
from dataclasses import dataclass, field
from typing import Any, Sequence

from commons.config import EtlConfig
from commons.models import CleanedRecord, SourceCompleteness

from .jaro_winkler import jaro_winkler


@dataclass(frozen=True)
class GovernanceCandidate:
    """低置信度或字段冲突引发的待人工治理项。"""

    kind: str
    reason: str
    left_external_id: str
    right_external_id: str | None = None
    score: float | None = None
    detail: dict[str, Any] = field(default_factory=dict)


@dataclass
class DedupCluster:
    """去重合并后的唯一成果簇，保留主记录、被合并来源与合并审计信息。"""

    canonical: CleanedRecord
    member_records: list[CleanedRecord]
    match_rule: str
    dedup_key: str | None
    similarity_score: float = 1.0
    conflicts: list[dict[str, Any]] = field(default_factory=list)


@dataclass
class DedupResult:
    """批量去重输出：合并簇 + 治理候选队列。"""

    clusters: list[DedupCluster] = field(default_factory=list)
    governance_candidates: list[GovernanceCandidate] = field(default_factory=list)


def exact_dedup_key(record: CleanedRecord) -> tuple[str, str] | None:
    """按主键优先级计算精确去重键（SPEC-ETL-002 §2.2 A）。

    返回 (rule_name, deterministic_key) 或 None（键全缺失）。
    """
    if record.doi:
        return "doi", f"doi:{record.doi}"
    if record.patent_no:
        return "patent_no", f"patent:{record.patent_no}"
    if record.title_norm and record.related_year is not None and record.authors:
        first_author = record.authors[0].name_norm
        if first_author:
            raw = f"{record.output_type.value}|{record.title_norm}|{record.related_year}|{first_author}"
            digest = hashlib.sha256(raw.encode("utf-8")).hexdigest()[:24]
            return "title_year_first_author", f"tya:{digest}"
    return None


def _title_shingles(title_norm: str, size: int = 3) -> set[str]:
    compact = title_norm.replace(" ", "")
    if not compact:
        return set()
    if len(compact) <= size:
        return {compact}
    return {compact[i : i + size] for i in range(len(compact) - size + 1)}


def _year_compatible(y1: int | None, y2: int | None, max_diff: int) -> bool:
    if y1 is None or y2 is None:
        return True
    return abs(y1 - y2) <= max_diff


def _merge_cluster_records(
    members: list[CleanedRecord],
    match_rule: str,
    dedup_key: str | None,
    similarity_score: float,
    governance_out: list[GovernanceCandidate],
) -> DedupCluster:
    """按 SPEC-ETL-002 §2.2 G 合并多源成果的机构、领域、关键词与来源完整度。"""
    primary = members[0]
    # 浅拷贝主记录核心字段，避免原地污染输入夹具
    merged_inst_ids: list[int] = []
    seen_inst_ids: set[int] = set()
    merged_inst_names: list[str] = []
    seen_inst_names: set[str] = set()
    merged_keywords: list[str] = []
    seen_kw: set[str] = set()
    merged_fields: list[str] = []
    seen_fields: set[str] = set()
    primary_candidates: list[str] = []
    merged_sources: list[str] = []
    seen_sources: set[str] = set()
    conflicts: list[dict[str, Any]] = []

    for rec in members:
        for iid in rec.institution_ids:
            if iid not in seen_inst_ids:
                seen_inst_ids.add(iid)
                merged_inst_ids.append(iid)
        for iname in rec.institution_names:
            if iname not in seen_inst_names:
                seen_inst_names.add(iname)
                merged_inst_names.append(iname)
        for kw in rec.keywords:
            if kw not in seen_kw:
                seen_kw.add(kw)
                merged_keywords.append(kw)
        for fc in rec.field_codes:
            if fc == "UNCLASSIFIED":
                continue
            if fc not in seen_fields:
                seen_fields.add(fc)
                merged_fields.append(fc)
        if rec.primary_field_code and rec.primary_field_code not in primary_candidates:
            primary_candidates.append(rec.primary_field_code)
        for sc in rec.source_codes or ([rec.source_code] if rec.source_code else []):
            if sc and sc not in seen_sources:
                seen_sources.add(sc)
                merged_sources.append(sc)

    if not merged_fields:
        merged_fields = ["UNCLASSIFIED"]
        chosen_primary: str | None = None
        unclassified = True
    elif len(primary_candidates) > 1:
        # 并集中存在主领域冲突时进人工队列，不默认取首项（SPEC-ETL-002 §2.2 G 2）
        chosen_primary = None
        unclassified = False
        conflicts.append(
            {
                "field": "primary_field_code",
                "values": list(primary_candidates),
            }
        )
        governance_out.append(
            GovernanceCandidate(
                kind="field_conflict",
                reason="merged_primary_field_conflict",
                left_external_id=primary.external_id,
                right_external_id=members[1].external_id if len(members) > 1 else None,
                detail={"candidates": list(primary_candidates)},
            )
        )
    else:
        chosen_primary = primary_candidates[0] if primary_candidates else merged_fields[0]
        unclassified = False

    # 显式化标题或引用量冲突，记录前后值而不篡改主记录事实（§2.2 G 5）
    distinct_citations = sorted({r.citation_count for r in members if r.citation_count is not None})
    if len(distinct_citations) > 1:
        conflicts.append({"field": "citation_count", "values": distinct_citations})

    completeness = SourceCompleteness.MULTI if len(merged_sources) > 1 else SourceCompleteness.SINGLE

    merged = CleanedRecord(
        external_id=primary.external_id,
        output_type=primary.output_type,
        title=primary.title,
        title_norm=primary.title_norm,
        related_year=primary.related_year,
        related_month=primary.related_month,
        related_date=primary.related_date,
        date_precision=primary.date_precision,
        source_id=primary.source_id,
        source_code=primary.source_code,
        source_url=primary.source_url,
        fetched_at=primary.fetched_at,
        snapshot_key=primary.snapshot_key,
        is_simulated=any(r.is_simulated for r in members),
        is_public=primary.is_public,
        source_record_version=max(r.source_record_version for r in members),
        doi=primary.doi or next((r.doi for r in members if r.doi), None),
        patent_no=primary.patent_no or next((r.patent_no for r in members if r.patent_no), None),
        project_no=primary.project_no or next((r.project_no for r in members if r.project_no), None),
        venue=primary.venue or next((r.venue for r in members if r.venue), None),
        volume=primary.volume or next((r.volume for r in members if r.volume), None),
        issue=primary.issue or next((r.issue for r in members if r.issue), None),
        pages=primary.pages or next((r.pages for r in members if r.pages), None),
        patent_type=primary.patent_type or next((r.patent_type for r in members if r.patent_type), None),
        legal_status=primary.legal_status or next((r.legal_status for r in members if r.legal_status), None),
        output_status=primary.output_status or next((r.output_status for r in members if r.output_status), None),
        applicants=primary.applicants or next((r.applicants for r in members if r.applicants), []),
        application_date=primary.application_date or next((r.application_date for r in members if r.application_date), None),
        grant_date=primary.grant_date or next((r.grant_date for r in members if r.grant_date), None),
        category=primary.category or next((r.category for r in members if r.category), None),
        starts_on=primary.starts_on or next((r.starts_on for r in members if r.starts_on), None),
        ends_on=primary.ends_on or next((r.ends_on for r in members if r.ends_on), None),
        award_name=primary.award_name or next((r.award_name for r in members if r.award_name), None),
        award_level=primary.award_level or next((r.award_level for r in members if r.award_level), None),
        awarding_body=primary.awarding_body or next((r.awarding_body for r in members if r.awarding_body), None),
        abstract=primary.abstract or next((r.abstract for r in members if r.abstract), None),
        keywords=merged_keywords,
        citation_count=max(distinct_citations) if distinct_citations else None,
        authors=primary.authors,
        institution_ids=merged_inst_ids,
        institution_names=merged_inst_names,
        field_codes=merged_fields,
        primary_field_code=chosen_primary,
        taxonomy_version=primary.taxonomy_version,
        unclassified=unclassified,
        source_codes=merged_sources,
        source_count=len(merged_sources),
        source_completeness=completeness,
        missing_fields=list(primary.missing_fields),
        truncated_fields=list(primary.truncated_fields),
        privacy_dropped_count=sum(r.privacy_dropped_count for r in members),
        dq_warnings=list(primary.dq_warnings),
        content_hash=primary.content_hash,
        fingerprint_version=primary.fingerprint_version,
    )
    return DedupCluster(
        canonical=merged,
        member_records=members,
        match_rule=match_rule,
        dedup_key=dedup_key,
        similarity_score=similarity_score,
        conflicts=conflicts,
    )


def dedup(records: Sequence[CleanedRecord], config: EtlConfig | None = None) -> DedupResult:
    """两级成果去重纯函数（SPEC-ETL-002 §2.1 / §2.2 A/B/G）。"""
    cfg = config or EtlConfig()
    result = DedupResult()
    if not records:
        return result

    # 1. 精确去重分组；缺少 DOI/专利号 且无 title_norm 的记录无法自动去重，直接进人工队列
    exact_groups: dict[str, list[CleanedRecord]] = {}
    exact_rules: dict[str, str] = {}
    exact_order: list[str] = []
    fuzzy_pool: list[CleanedRecord] = []

    for rec in records:
        key_info = exact_dedup_key(rec)
        if key_info is not None:
            rule, key = key_info
            if key not in exact_groups:
                exact_groups[key] = []
                exact_rules[key] = rule
                exact_order.append(key)
            exact_groups[key].append(rec)
        else:
            if not rec.title_norm:
                result.governance_candidates.append(
                    GovernanceCandidate(
                        kind="missing_dedup_key",
                        reason="missing_doi_patent_and_title",
                        left_external_id=rec.external_id,
                    )
                )
            fuzzy_pool.append(rec)

    # 先把精确分组压实为初步候选列表，再与模糊池一起做 title_norm 近似去重
    working_clusters: list[tuple[list[CleanedRecord], str, str | None]] = [
        (exact_groups[k], exact_rules[k], k) for k in exact_order
    ]
    for rec in fuzzy_pool:
        working_clusters.append(([rec], "singleton", None))

    # 2. 基于 title_norm shingle 倒排召回 + Jaro-Winkler 模糊去重
    shingle_index: dict[str, list[int]] = {}
    merged_flags = [False] * len(working_clusters)

    for idx, (members, _, _) in enumerate(working_clusters):
        rep = members[0]
        if not rep.title_norm:
            continue
        for sg in _title_shingles(rep.title_norm):
            shingle_index.setdefault(sg, []).append(idx)

    for i in range(len(working_clusters)):
        if merged_flags[i]:
            continue
        base_members, base_rule, base_key = working_clusters[i]
        rep_i = base_members[0]
        sim_used = 1.0

        if rep_i.title_norm:
            cand_indices: set[int] = set()
            for sg in _title_shingles(rep_i.title_norm):
                for j in shingle_index.get(sg, ()):
                    if j > i and not merged_flags[j]:
                        cand_indices.add(j)

            for j in sorted(cand_indices):
                cand_members, _, _ = working_clusters[j]
                rep_j = cand_members[0]
                if rep_i.output_type is not rep_j.output_type:
                    continue
                if not _year_compatible(rep_i.related_year, rep_j.related_year, cfg.fuzzy_max_year_diff):
                    continue
                # 若两条记录均有明确且不同的 DOI/专利号，不可错误模糊合并
                if rep_i.doi and rep_j.doi and rep_i.doi != rep_j.doi:
                    continue
                if rep_i.patent_no and rep_j.patent_no and rep_i.patent_no != rep_j.patent_no:
                    continue

                sim = jaro_winkler(rep_i.title_norm, rep_j.title_norm)
                if sim >= cfg.fuzzy_dedup_threshold:
                    base_members.extend(cand_members)
                    merged_flags[j] = True
                    base_rule = "fuzzy_title_jw" if base_rule == "singleton" else f"{base_rule}+fuzzy"
                    sim_used = min(sim_used, sim)
                elif sim >= cfg.fuzzy_review_threshold:
                    # 边界低置信度样本进入人工队列，不自动合并（SPEC-ETL-002 §2.2 B 3）
                    result.governance_candidates.append(
                        GovernanceCandidate(
                            kind="fuzzy_dedup_review",
                            reason="borderline_title_similarity",
                            left_external_id=rep_i.external_id,
                            right_external_id=rep_j.external_id,
                            score=round(sim, 4),
                            detail={
                                "left_title": rep_i.title,
                                "right_title": rep_j.title,
                                "threshold_low": cfg.fuzzy_review_threshold,
                                "threshold_high": cfg.fuzzy_dedup_threshold,
                            },
                        )
                    )

        merged_flags[i] = True
        result.clusters.append(
            _merge_cluster_records(
                base_members,
                base_rule,
                base_key,
                round(sim_used, 4),
                result.governance_candidates,
            )
        )

    return result
