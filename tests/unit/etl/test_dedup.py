"""成果两级去重与多值归并单元测试（SPEC-ETL-002 AC-1/AC-2/AC-7/AC-10）。"""

from commons.config import EtlConfig
from commons.models import SourceCompleteness, SourceSpec
from etl.clean import clean_record
from etl.dedup import dedup, exact_dedup_key, jaro_winkler


def _src(sid: int, code: str) -> SourceSpec:
    return SourceSpec(
        source_id=sid,
        source_code=code,
        source_name=code,
        robots_allowed=True,
        license="CC0",
        rate_limit=1.0,
    )


def test_exact_dedup_priority_keys_and_missing_key_to_governance() -> None:
    s1 = _src(1, "openalex")
    s2 = _src(2, "dblp")

    r1 = clean_record(
        {
            "external_id": "e1",
            "output_type": "paper",
            "title": "Exact Dedup Paper",
            "publish_date": "2024-01-01",
            "doi": "10.1000/test.doi",
            "source_url": "https://s1/1",
            "fetched_at": "2026-12-04T00:00:00Z",
            "keywords": ["Graph", "ETL"],
            "fields": ["Artificial Intelligence"],
            "authors": [{"name": "Alice Wang", "raw_affiliation": "BUAA"}],
        },
        s1,
    )
    r2 = clean_record(
        {
            "external_id": "e2",
            "output_type": "paper",
            "title": "Exact Dedup Paper (Different Title Variant)",
            "publish_date": "2024",
            "doi": "https://doi.org/10.1000/TEST.DOI",
            "source_url": "https://s2/2",
            "fetched_at": "2026-12-04T00:01:00Z",
            "keywords": ["ETL", "Deduplication"],
            "fields": ["Databases"],
            "authors": [{"name": "Wang, Alice", "raw_affiliation": "清华大学"}],
        },
        s2,
    )
    assert r1 is not None and r2 is not None
    assert exact_dedup_key(r1) == exact_dedup_key(r2)

    res1 = dedup([r1, r2])
    res2 = dedup([r1, r2])
    assert len(res1.clusters) == 1
    assert len(res2.clusters) == 1
    merged = res1.clusters[0].canonical
    # 多值并集去重 & 来源完整度 single -> multi（AC-10）
    assert merged.source_completeness is SourceCompleteness.MULTI
    assert merged.source_count == 2
    assert set(merged.source_codes) == {"openalex", "dblp"}
    assert merged.institution_ids == [1001, 1002]
    assert merged.keywords == ["Graph", "ETL", "Deduplication"]
    # 主领域冲突进人工治理队列，不默认取首项
    assert merged.primary_field_code is None
    assert any(g.kind == "field_conflict" for g in res1.governance_candidates)


def test_title_year_author_fallback_key() -> None:
    s1 = _src(1, "cnki_open")
    r1 = clean_record(
        {
            "external_id": "tya1",
            "output_type": "paper",
            "title": "No DOI Fallback Study",
            "publish_date": "2023",
            "source_url": "https://s1/a",
            "fetched_at": "2026-12-04T00:00:00Z",
            "authors": [{"name": "张三"}],
        },
        s1,
    )
    r2 = clean_record(
        {
            "external_id": "tya2",
            "output_type": "paper",
            "title": "No DOI Fallback Study!",
            "publish_date": "2023-06-01",
            "source_url": "https://s1/b",
            "fetched_at": "2026-12-04T00:00:00Z",
            "authors": [{"name": "张三"}],
        },
        s1,
    )
    assert r1 is not None and r2 is not None
    rule, _ = exact_dedup_key(r1) or ("", "")
    assert rule == "title_year_first_author"
    res = dedup([r1, r2])
    assert len(res.clusters) == 1


def test_fuzzy_dedup_thresholds_and_config_override() -> None:
    s1 = _src(1, "src_a")
    title_a = "scalable academic entity resolution framework"
    title_b = "scalable academic entity resolution frameworx"  # 极高相似度 >= 0.92
    title_c = "scalable academic entity linking architectures"  # 落在中低区间测试

    sim_ab = jaro_winkler(title_a, title_b)
    assert sim_ab >= 0.92

    ra = clean_record(
        {
            "external_id": "fa",
            "output_type": "paper",
            "title": title_a,
            "publish_date": "2024",
            "source_url": "https://a",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        s1,
    )
    rb = clean_record(
        {
            "external_id": "fb",
            "output_type": "paper",
            "title": title_b,
            "publish_date": "2025",  # 年份差 1
            "source_url": "https://b",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        s1,
    )
    rb_far_year = clean_record(
        {
            "external_id": "fb_far",
            "output_type": "paper",
            "title": title_b,
            "publish_date": "2020",  # 年份差 > 1，不可合并
            "source_url": "https://b2",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        s1,
    )
    assert ra is not None and rb is not None and rb_far_year is not None

    default_res = dedup([ra, rb, rb_far_year])
    assert len(default_res.clusters) == 2

    # 修改配置阈值即可生效，无需改代码（AC-7）
    strict_cfg = EtlConfig(fuzzy_dedup_threshold=0.995, fuzzy_review_threshold=0.90)
    strict_res = dedup([ra, rb], config=strict_cfg)
    assert len(strict_res.clusters) == 2
    assert any(g.kind == "fuzzy_dedup_review" for g in strict_res.governance_candidates)

    # 验证 title_c 不误合并
    rc = clean_record(
        {
            "external_id": "fc",
            "output_type": "paper",
            "title": title_c,
            "publish_date": "2024",
            "source_url": "https://c",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        s1,
    )
    assert rc is not None
    assert len(dedup([ra, rc]).clusters) == 2


def test_missing_title_norm_goes_to_governance() -> None:
    s1 = _src(1, "src_a")
    r = clean_record(
        {
            "external_id": "notitle_norm",
            "output_type": "paper",
            "title": "!!!",  # title 非空但清洗后 title_norm 为空，且无 DOI/专利号
            "source_url": "https://x",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        s1,
    )
    assert r is not None
    res = dedup([r])
    assert len(res.clusters) == 1
    assert any(g.kind == "missing_dedup_key" for g in res.governance_candidates)
