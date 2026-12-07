"""增量指纹与变更分类单元测试（SPEC-ETL-003 AC-1/AC-2/AC-7/AC-8）。"""

from commons.config import EtlConfig
from commons.models import ChangeKind, SourceSpec
from etl.clean import clean_record
from etl.incremental import (
    classify_change,
    compute_fingerprint,
    detect_removed_candidates,
    determine_event_type,
)


def _src() -> SourceSpec:
    return SourceSpec(
        source_id=1,
        source_code="openalex",
        source_name="OpenAlex",
        robots_allowed=True,
        license="CC0",
        rate_limit=1.0,
        supports_diff=True,
    )


def test_fingerprint_determinism_ignores_runtime_fields() -> None:
    src = _src()
    r1 = clean_record(
        {
            "external_id": "fp_1",
            "output_type": "paper",
            "title": "Incremental Fingerprint Study",
            "publish_date": "2025-03-01",
            "doi": "10.1000/fp.1",
            "fields": ["Databases", "Artificial Intelligence"],
            "citation_count": 5,
            "source_url": "https://openalex.org/W1",
            "fetched_at": "2026-12-04T01:00:00Z",
            "authors": [{"name": "Alice", "author_order": 1, "raw_affiliation": "BUAA"}],
        },
        src,
    )
    r2 = clean_record(
        {
            "external_id": "fp_1",
            "output_type": "paper",
            "title": "Incremental Fingerprint Study",
            "publish_date": "2025-03-01",
            "doi": "10.1000/fp.1",
            # 领域集合顺序不同，抓取时间不同
            "fields": ["Artificial Intelligence", "Databases"],
            "citation_count": 5,
            "source_url": "https://openalex.org/W1",
            "fetched_at": "2026-12-05T12:30:00Z",
            "authors": [{"name": "Alice", "author_order": 1, "raw_affiliation": "BUAA"}],
        },
        src,
    )
    assert r1 is not None and r2 is not None
    fp1 = compute_fingerprint(r1)
    fp2 = compute_fingerprint(r2)
    assert len(fp1) == 64
    assert fp1 == fp2

    c_new = classify_change(r1, stored_fingerprint=None)
    assert c_new.change_kind is ChangeKind.NEW
    c_unchanged = classify_change(r2, stored_fingerprint=fp1, stored_version="v1")
    assert c_unchanged.change_kind is ChangeKind.UNCHANGED
    assert determine_event_type(ChangeKind.UNCHANGED, ()) is None


def test_field_change_and_fingerprint_version_upgrade() -> None:
    src = _src()
    r1 = clean_record(
        {
            "external_id": "fp_2",
            "output_type": "paper",
            "title": "Original Title",
            "publish_date": "2025-01-01",
            "fields": ["Databases"],
            "citation_count": 5,
            "source_url": "https://openalex.org/W2",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        src,
    )
    assert r1 is not None
    fp1 = compute_fingerprint(r1)

    r1_mod = clean_record(
        {
            "external_id": "fp_2",
            "output_type": "paper",
            "title": "Original Title",
            "publish_date": "2025-01-01",
            "fields": ["Databases"],
            "citation_count": 9,  # 检索/统计字段变化
            "source_url": "https://openalex.org/W2",
            "fetched_at": "2026-12-04T02:00:00Z",
        },
        src,
    )
    assert r1_mod is not None
    prev_map = {"citation_count": 5}
    cls_upd = classify_change(r1_mod, stored_fingerprint=fp1, stored_version="v1", previous_fields=prev_map)
    assert cls_upd.change_kind is ChangeKind.UPDATED
    assert "citation_count" in cls_upd.changed_fields
    assert determine_event_type(ChangeKind.UPDATED, cls_upd.changed_fields) == "output.corrected"

    # 指纹基线版本变化时强制按 UPDATED 重算，禁止混比（R2 ④）
    cfg_v2 = EtlConfig(fingerprint_version="v2")
    cls_v2 = classify_change(r1, stored_fingerprint=fp1, stored_version="v1", config=cfg_v2)
    assert cls_v2.change_kind is ChangeKind.UPDATED
    assert cls_v2.changed_fields == ("fingerprint_version",)


def test_removed_rule_cursor_vs_diff_source() -> None:
    misses = {"ext_a": 3, "ext_b": 2, "ext_c": 4}
    active_elsewhere = {"ext_a": False, "ext_b": False, "ext_c": True}
    # 游标增量源绝不判 REMOVED（R10 条件 ①）
    assert detect_removed_candidates(misses, active_elsewhere, supports_diff=False) == []
    # 差集源仅连续 >= 3 次缺失且无其他活跃来源才下架
    assert detect_removed_candidates(misses, active_elsewhere, supports_diff=True) == ["ext_a"]

    # 配置化修改连续周期阈值
    cfg = EtlConfig(removed_missing_cycles=2)
    assert detect_removed_candidates(misses, active_elsewhere, supports_diff=True, config=cfg) == [
        "ext_a",
        "ext_b",
    ]
