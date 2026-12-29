"""清洗验收：精度、来源、隐私、缺值、多源字段及截断。"""
from copy import deepcopy

import pytest

from etl.clean import clean_batch, clean_record, name_normalize, parse_date, text, title_normalize


@pytest.mark.parametrize("value,expected", [("2026", (2026,None,None,"year")), ("2026/02",(2026,2,None,"month")), ("2024-02-29",(2024,2,"2024-02-29","day")), ("2026-02-29",(None,None,None,"unknown")), ("0000",(None,None,None,"unknown")), ("2026-13",(None,None,None,"unknown")), (None,(None,None,None,"unknown"))])
def test_date_precision(value, expected):
    assert parse_date(value) == expected


def test_date_fallback():
    assert parse_date("invalid", "2023")[0] == 2023
    assert parse_date("2025/11/09")[2] == "2025-11-09"


def test_normalize():
    assert title_normalize(' ！<b>ＡI</b>\x00 &amp; Data。 ') == "ai & data"
    assert name_normalize(" Li,  Ming. ") == "liming"
    assert text(b"Hello\tWorld\x01") == "Hello World"
    assert title_normalize("!!!") == ""


def test_four_types(sample, etl_source):
    result = clean_batch(sample["records"], etl_source, formal=False)
    assert [r.output_type for r in result.records] == ["paper","patent","project","award"]
    assert [r.date_precision for r in result.records] == ["year","month","day","unknown"]
    assert result.records[0].doi_norm == "10.9999/synthetic"
    assert result.records[1].patent_no == "CN123456789A"
    assert result.records[0].details["volume"] is None
    assert "missing:volume" in result.records[0].warnings
    assert all(r.source_code and r.source_url and r.fetched_at for r in result.records)


def test_privacy_and_missing(sample, etl_source):
    raw = deepcopy(sample["records"][0])
    raw.update(email="private@invalid.test", abstract="contact private@invalid.test", keywords=["safe", "13812345678"], phone="13812345678")
    raw["authors"] = [{"name":"John Smith", "order":2,"email":"private@invalid.test","affiliation":"Demo University"}, {"name":"J. Smith", "order":1}, {"name":""}]
    etl_source.institution_aliases = {"demo": [7]}
    r = clean_record(raw, etl_source, formal=False)
    assert r.abstract is None and r.keywords == ["safe"]
    assert "private@invalid.test" not in r.model_dump_json() and "13812345678" not in r.model_dump_json()
    assert r.warnings.count("privacy_filtered") >= 4
    assert r.authors[0].display_name == "Smith, John" and r.authors[0].author_order == 2
    assert r.authors[1].display_name == "J. Smith"
    assert r.institution_ids == [7] and r.authors[0].raw_affiliation == "Demo University"


def test_fields_dictionary_and_ambiguity(sample, etl_source):
    raw = deepcopy(sample["records"][0])
    raw.update(fields=["Software","custom ML"], authors=[{"name":"甲乙","affiliation":"Demo","order":1}])
    etl_source.field_mapping = {"Software":"CS"}
    etl_source.field_keywords = {"ML":"AI"}
    etl_source.institution_aliases = {"demo":[1,2]}
    r = clean_record(raw, etl_source, formal=False)
    assert r.fields == ["AI","CS"] and r.primary_field is None
    assert r.institution_ids == [] and "ambiguous:institution" in r.warnings


def test_invalid_and_truncation(sample, etl_source):
    raw = deepcopy(sample["records"][0])
    raw.update(title="T"*600, doi="bad", patentNo="wrong", source_url=None, fetched_at=None, type="unknown")
    r = clean_record(raw, etl_source, formal=False)
    assert len(r.title) == 512 and "truncated:title" in r.warnings
    assert r.doi_norm is None and r.patent_no is None and r.output_type == "UNKNOWN"
    assert r.fields == ["UNCLASSIFIED"] and r.citation_count is None and r.fetched_at is None
    raw["fetched_at"] = "invalid"
    assert clean_record(raw, etl_source, formal=False) is None
    raw["fetched_at"] = "2026-12-04T00:00:00"
    assert clean_record(raw, etl_source, formal=False) is None
    assert clean_batch([None,{}, {"title":None}], etl_source, formal=False).skipped == 3


def test_admission_and_purity(sample, etl_source):
    raw = sample["records"][0]
    before = deepcopy(raw)
    with pytest.raises(ValueError,match="合成"):
        clean_record(raw, etl_source)
    assert clean_record(raw, etl_source, formal=False) == clean_record(raw, etl_source, formal=False)
    assert raw == before
    etl_source.approved=False
    with pytest.raises(ValueError,match="准入"):
        clean_record(None, etl_source, formal=False)


def test_type_details_dates(sample, etl_source):
    raw=deepcopy(sample["records"][1])
    raw["details"]={"filingDate":"2020-02-29","grantDate":"2021-02-29"}
    r=clean_record(raw, etl_source, formal=False)
    assert r.details["filingDate"]=="2020-02-29" and r.details["grantDate"] is None


def test_illegal_row_does_not_break_batch(etl_source):
    result=clean_batch(["invalid",{"title":"x","authors":[None]}, {"title":b"\xff"}, {"title":"x","authors":[{"name":"x","order":-1}]}],etl_source,formal=False)
    assert result.skipped==4
    assert [item.reason for item in result.rejections] == [
        "invalid_record", "invalid_fields", "invalid_binary_field", "invalid_fields"]


def test_chinese_author_display_order():
    from etl.clean.names import normalize_author_display

    assert normalize_author_display("一飞 刘") == "刘一飞"
    assert normalize_author_display("静 赵") == "赵静"
    assert normalize_author_display("程 翔") == "程翔"
    assert normalize_author_display("强 赵") == "赵强"
    assert normalize_author_display("Liqiang 励强 Liu 刘") == "刘励强"
    assert normalize_author_display("Wei 刘 Liu 伟") == "刘伟"
    # 日文姓名姓氏在前且不在中文姓氏表内时保持原样
    assert normalize_author_display("山中 雄一") == "山中 雄一"
    assert normalize_author_display("Praveen Pandey") == "Praveen Pandey"
