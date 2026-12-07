"""内容指纹与增量变更分类（SPEC-ETL-003 R2/R3/R10、§2.5 P1/P2/P4/P5）。

核心原则：
- 指纹字段清单与顺序取自 EtlConfig.fingerprint_fields，不硬编码；
- 禁止把 fetched_at、traceId 等运行时字段纳入指纹，确保不变重放产出 UNCHANGED；
- 游标增量源绝不根据游标缺失判定 REMOVED，仅差集/全量校核源且连续 3 次未命中才下架。
"""

from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass
from typing import Any, Mapping, Sequence

from commons.config import EtlConfig
from commons.models import ChangeKind, CleanedRecord


@dataclass(frozen=True)
class ChangeClassification:
    """单条记录的增量变更判定结果。"""

    external_id: str
    change_kind: ChangeKind
    fingerprint: str
    fingerprint_version: str
    changed_fields: tuple[str, ...] = ()


def _extract_fingerprint_value(record: CleanedRecord, field_name: str) -> Any:
    """按固定规范化口径提取参与指纹计算的字段值（R2 ②）。"""
    if field_name == "authors":
        return [
            {
                "name_norm": a.name_norm,
                "author_order": a.author_order,
                "raw_affiliation": a.raw_affiliation,
            }
            for a in record.authors
        ]
    if field_name == "field_codes":
        return sorted(set(record.field_codes))
    if field_name == "output_type":
        return record.output_type.value
    if field_name == "date_precision":
        return record.date_precision.value
    if field_name == "keywords":
        return sorted(set(record.keywords))
    if field_name == "institution_ids":
        return sorted(set(record.institution_ids))
    return getattr(record, field_name, None)


def compute_fingerprint(record: CleanedRecord, config: EtlConfig | None = None) -> str:
    """按配置有序字段计算 64 位小写 SHA-256 内容指纹（SPEC-ETL-003 R2）。"""
    cfg = config or EtlConfig()
    ordered_pairs: list[tuple[str, Any]] = [
        (fname, _extract_fingerprint_value(record, fname))
        for fname in cfg.fingerprint_fields
    ]
    canonical_payload = {
        "version": cfg.fingerprint_version,
        "fields": ordered_pairs,
    }
    canonical_json = json.dumps(
        canonical_payload,
        ensure_ascii=False,
        separators=(",", ":"),
        sort_keys=False,
    )
    return hashlib.sha256(canonical_json.encode("utf-8")).hexdigest()


def classify_change(
    record: CleanedRecord,
    stored_fingerprint: str | None,
    stored_version: str | None = None,
    config: EtlConfig | None = None,
    previous_fields: Mapping[str, Any] | None = None,
) -> ChangeClassification:
    """判定记录属于 NEW / UNCHANGED / UPDATED（R3）。

    若指纹版本发生变化（R2 ④），不允许新旧指纹混比，统一按 UPDATED 重算。
    """
    cfg = config or EtlConfig()
    fp = compute_fingerprint(record, cfg)
    record.content_hash = fp
    record.fingerprint_version = cfg.fingerprint_version

    if stored_fingerprint is None:
        return ChangeClassification(
            external_id=record.external_id,
            change_kind=ChangeKind.NEW,
            fingerprint=fp,
            fingerprint_version=cfg.fingerprint_version,
        )

    if stored_version is not None and stored_version != cfg.fingerprint_version:
        return ChangeClassification(
            external_id=record.external_id,
            change_kind=ChangeKind.UPDATED,
            fingerprint=fp,
            fingerprint_version=cfg.fingerprint_version,
            changed_fields=("fingerprint_version",),
        )

    if fp == stored_fingerprint:
        return ChangeClassification(
            external_id=record.external_id,
            change_kind=ChangeKind.UNCHANGED,
            fingerprint=fp,
            fingerprint_version=cfg.fingerprint_version,
        )

    changed: list[str] = []
    if previous_fields is not None:
        for fname in cfg.fingerprint_fields:
            new_val = _extract_fingerprint_value(record, fname)
            if previous_fields.get(fname) != new_val:
                changed.append(fname)

    return ChangeClassification(
        external_id=record.external_id,
        change_kind=ChangeKind.UPDATED,
        fingerprint=fp,
        fingerprint_version=cfg.fingerprint_version,
        changed_fields=tuple(changed),
    )


def determine_event_type(
    change_kind: ChangeKind,
    changed_fields: Sequence[str],
    config: EtlConfig | None = None,
) -> str | None:
    """按 SPEC-ETL-003 P2 决定发出的事件类型；UNCHANGED 不发事件。"""
    if change_kind is ChangeKind.UNCHANGED:
        return None
    if change_kind in (ChangeKind.NEW, ChangeKind.REMOVED):
        return "output.ingested"
    cfg = config or EtlConfig()
    if any(f in cfg.search_stats_impact_fields for f in changed_fields):
        return "output.corrected"
    return "output.ingested"


def detect_removed_candidates(
    missing_counts: Mapping[str, int],
    other_active_sources: Mapping[str, bool],
    supports_diff: bool,
    config: EtlConfig | None = None,
) -> list[str]:
    """判定满足下架条件（R10）的来源记录列表。

    规则：
    1. 游标增量源（supports_diff=False）永不判定 REMOVED；
    2. 连续 missing_counts[ext_id] >= config.removed_missing_cycles（默认 3）；
    3. 该成果不存在其他仍在供给的活动来源。
    """
    if not supports_diff:
        return []
    cfg = config or EtlConfig()
    removed: list[str] = []
    for ext_id, misses in missing_counts.items():
        if misses >= cfg.removed_missing_cycles and not other_active_sources.get(ext_id, False):
            removed.append(ext_id)
    return sorted(removed)
