"""清洗与字段归一单元测试（SPEC-ETL-001 AC-1~AC-7、R1~R11）。"""

import json
from pathlib import Path

import pytest

from commons.config import ConfigError, EtlConfig, load_etl_config
from commons.models import DatePrecision, OutputType, RawAuthor, RawRecord, SourceSpec
from etl.clean import (
    DictionaryLoadError,
    FieldTaxonomyDict,
    InstitutionDict,
    clean_batch,
    clean_record,
    normalize_date,
    normalize_doi,
    normalize_output_type,
    normalize_patent_no,
    normalize_person_name,
    normalize_title,
)

SAMPLE_FILE = Path(__file__).resolve().parents[3] / "data" / "samples" / "etl_mixed_outputs.json"


def _source() -> SourceSpec:
    return SourceSpec(
        source_id=1,
        source_code="openalex_sample",
        source_name="OpenAlex 公开样本",
        robots_allowed=True,
        license="CC0",
        rate_limit=1.0,
        supports_diff=True,
    )


def test_date_normalization_precision_and_fallback() -> None:
    assert normalize_date("2025-05-18")[:4] == (DatePrecision.DAY, 2025, 5, "2025-05-18")
    assert normalize_date("2025-05")[:4] == (DatePrecision.MONTH, 2025, 5, None)
    assert normalize_date("2025")[:4] == (DatePrecision.YEAR, 2025, None, None)
    # 非法日期回退年份，不臆造月日
    p, y, m, d, fb = normalize_date("2025-02-30", fallback_year=2025)
    assert (p, y, m, d, fb) == (DatePrecision.YEAR, 2025, None, None, True)
    assert normalize_date("not-a-date")[:4] == (DatePrecision.UNKNOWN, None, None, None)
    p, y, m, d, fb = normalize_date(None, fallback_dates=("2024-06-15",))
    assert (p, y, m, d, fb) == (DatePrecision.DAY, 2024, 6, "2024-06-15", True)


def test_patent_date_fallback_prefers_grant_date() -> None:
    cleaned = clean_record(
        {
            "external_id": "patent_date_fallback",
            "output_type": "patent",
            "title": "Patent with source dates",
            "application_date": "2020-01-02",
            "grant_date": "2024-06-15",
            "source_url": "https://example.org/patent",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        _source(),
    )

    assert cleaned is not None
    assert cleaned.date_precision is DatePrecision.DAY
    assert cleaned.related_year == 2024
    assert cleaned.related_date == "2024-06-15"
    assert "date_fallback_used" in cleaned.dq_warnings


def test_person_title_doi_patent_type_normalization() -> None:
    orig_en, norm_en = normalize_person_name("Wei Zhang")
    assert orig_en == "Zhang, Wei"
    assert norm_en == "zhangwei"

    # 外文缩写仅保留原文不展开（R2）
    orig_abbr, norm_abbr = normalize_person_name("J. Smith")
    assert orig_abbr == "Smith, J."
    assert norm_abbr == "smithj"

    orig_cn, norm_cn = normalize_person_name("  李  明 ")
    assert orig_cn == "李 明"
    assert norm_cn == "李明"

    assert normalize_title("<b>Deep</b>　Learning：A Survey!") == "deep learning a survey"
    assert normalize_doi("https://doi.org/10.1145/1234.5678") == ("10.1145/1234.5678", True)
    assert normalize_doi("not-a-doi") == (None, False)
    assert normalize_patent_no("CN-118900123-A") == ("CN118900123A", True)
    assert normalize_patent_no("bad!") == (None, False)

    assert normalize_output_type("journal-article") is OutputType.PAPER
    assert normalize_output_type("invention") is OutputType.PATENT
    assert normalize_output_type("grant") is OutputType.PROJECT
    assert normalize_output_type("prize") is OutputType.AWARD
    assert normalize_output_type("blog-post") is OutputType.UNKNOWN


def test_clean_four_types_sample_and_downstream_fields() -> None:
    payload = json.loads(SAMPLE_FILE.read_text(encoding="utf-8"))
    src = SourceSpec(**payload["source"])
    res = clean_batch(payload["records"], src)

    assert res.total == 5
    assert res.succeeded == 5
    assert res.rejected == 0
    assert res.unclassified_count == 1  # awd_001 未命中领域映射 -> UNCLASSIFIED

    by_id = {r.external_id: r for r in res.records}
    paper = by_id["oa_paper_001"]
    assert paper.output_type is OutputType.PAPER
    assert paper.doi == "10.1145/1234567.8901234"
    assert paper.title_norm == "deep academic knowledge graph retrieval"
    assert paper.institution_ids == [1001, 1002]
    assert paper.primary_field_code == "CS_AI"
    assert paper.source_codes == ["openalex_sample"]
    assert paper.source_url == "https://openalex.org/W1001"
    assert paper.fetched_at == "2026-12-04T06:00:00Z"

    # R9 隐私过滤：email 字段及正文中的邮箱/手机号 0 泄漏
    assert paper.privacy_dropped_count >= 3
    assert "testuser@example.org" not in (paper.abstract or "")
    assert "13800138000" not in (paper.abstract or "")

    # R11 可能需要字段在缺失时保留 None 并记缺失标记，不删除、不臆造
    patent = by_id["pat_001"]
    assert patent.output_type is OutputType.PATENT
    assert patent.patent_no == "CN118900123A"
    assert patent.legal_status is None
    assert "legal_status" in patent.missing_fields
    assert patent.citation_count is None
    assert "citation_count" in patent.missing_fields

    project = by_id["prj_001"]
    assert project.output_type is OutputType.PROJECT
    assert project.field_codes == ["CS"]

    award = by_id["awd_001"]
    assert award.output_type is OutputType.AWARD
    assert award.date_precision is DatePrecision.UNKNOWN
    assert award.field_codes == ["UNCLASSIFIED"]
    assert award.primary_field_code is None
    assert award.unclassified is True


def test_clean_empty_invalid_and_truncation() -> None:
    src = _source()
    long_title = "A" * 600
    records = [
        None,
        {},
        {"external_id": "bad_type", "output_type": "unknown_kind", "title": "X"},
        {"external_id": "no_title", "output_type": "paper", "title": ""},
        RawRecord(
            external_id="long_1",
            output_type="paper",
            title=long_title,
            source_url=None,
            fetched_at=None,
            authors=[RawAuthor(name="Alice")],
        ),
    ]
    res = clean_batch(records, src)
    assert res.total == 5
    assert res.skipped == 2
    assert res.rejected == 2
    assert res.succeeded == 1
    assert res.truncated_count == 1
    rec = res.records[0]
    assert len(rec.title) == 512
    assert "title" in rec.truncated_fields
    assert "missing_source_url" in rec.dq_warnings
    assert "missing_fetched_at" in rec.dq_warnings


def test_bad_citation_values_do_not_abort_batch_or_become_zero() -> None:
    src = _source()
    base = {
        "output_type": "paper",
        "title": "Citation normalization",
        "source_url": "https://example.org/output",
        "fetched_at": "2026-12-04T00:00:00Z",
    }
    result = clean_batch(
        [
            {**base, "external_id": "citation_many", "citation_count": "many"},
            {**base, "external_id": "citation_negative", "citation_count": -3},
            {**base, "external_id": "citation_valid", "citation_count": "12"},
            {**base, "external_id": "invalid_title", "title": {"unexpected": "object"}},
        ],
        src,
    )

    assert result.total == 4
    assert result.succeeded == 3
    assert result.rejected == 1
    records = {record.external_id: record for record in result.records}
    assert records["citation_many"].citation_count is None
    assert "citation_count" in records["citation_many"].missing_fields
    assert "invalid_citation_count:unparseable" in records["citation_many"].dq_warnings
    assert records["citation_negative"].citation_count is None
    assert "invalid_citation_count:negative" in records["citation_negative"].dq_warnings
    assert records["citation_valid"].citation_count == 12
    assert any(warning.startswith("rejected_record_index:3:invalid_input:") for warning in result.warnings)


def test_contract_models_use_pydantic_v2() -> None:
    from pydantic import BaseModel

    assert isinstance(_source(), BaseModel)
    assert isinstance(
        RawRecord(external_id="model", output_type="paper", title="A", source_url=None, fetched_at=None),
        BaseModel,
    )


def test_dictionary_and_config_fail_fast(tmp_path: Path) -> None:
    with pytest.raises(DictionaryLoadError):
        InstitutionDict.from_json_file(tmp_path / "missing_inst.json")
    with pytest.raises(DictionaryLoadError):
        FieldTaxonomyDict.from_json_file(tmp_path / "missing_tax.json")
    with pytest.raises(ConfigError):
        load_etl_config(overrides={"fuzzy_dedup_threshold": 0.5, "fuzzy_review_threshold": 0.8})
    with pytest.raises(ConfigError):
        EtlConfig(version="")

    inst_file = tmp_path / "inst.json"
    inst_file.write_text(
        json.dumps(
            {
                "aliases": {"buaa": {"id": 1001, "name": "北京航空航天大学"}},
                "whitelist": {"fudan": {"id": 1006, "name": "复旦大学"}},
            },
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )
    inst = InstitutionDict.from_json_file(inst_file)
    assert inst.resolve("Fudan University") == (1006, "复旦大学")

    tax_file = tmp_path / "tax.json"
    tax_file.write_text(
        json.dumps(
            {
                "taxonomy_version": "v2",
                "exact": {"robotics": "CS_ROBOT"},
                "keywords": [["embodied", "CS_ROBOT"]],
            }
        ),
        encoding="utf-8",
    )
    tax = FieldTaxonomyDict.from_json_file(tax_file)
    assert tax.map_labels([], fallback_text="embodied intelligence") == (["CS_ROBOT"], "CS_ROBOT", False)

    cfg_file = tmp_path / "etl_cfg.json"
    cfg_file.write_text(
        json.dumps(
            {
                "version": "1.1.0",
                "fuzzy_dedup_threshold": 0.93,
                "disambig_weights": {"name": 0.4, "institution": 0.2, "coauthor": 0.2, "field": 0.2},
            }
        ),
        encoding="utf-8",
    )
    loaded_cfg = load_etl_config(
        path=cfg_file,
        env={"ASP_ETL_ALLOW_SIMULATED": "true", "ASP_ETL_DIVERGE_ALERT_THRESHOLD": "0.25"},
    )
    assert loaded_cfg.fuzzy_dedup_threshold == 0.93
    assert loaded_cfg.allow_simulated is True
    assert loaded_cfg.diverge_alert_threshold == 0.25


def test_clean_record_non_dict_privacy_and_citation_zero_not_fabricated() -> None:
    src = _source()
    raw = RawRecord(
        external_id="p_zero_check",
        output_type="paper",
        title="Privacy Test 13912345678",
        source_url="https://example.org/p1",
        fetched_at="2026-12-04T00:00:00Z",
        citation_count=None,
        extra={"email": "leak@example.com", "nested": {"phone": "13900001111"}},
    )
    cleaned = clean_record(raw, src)
    assert cleaned is not None
    assert cleaned.citation_count is None
    assert "13912345678" not in cleaned.title
    assert cleaned.privacy_dropped_count >= 3
