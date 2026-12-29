"""未来年份元数据异常的清洗规则与事实库下架维护。"""
from datetime import date

from etl.clean import clean_batch, clean_record, max_plausible_year, year_plausible
from etl.merge.repair import retire_implausible_years

TODAY = date(2026, 12, 29)


def test_year_plausibility_boundary():
    """最多允许领先当前 UTC 年 1 年，更远年份判为元数据异常。"""
    assert max_plausible_year(TODAY) == 2027
    assert year_plausible(None, today=TODAY)
    assert year_plausible(2027, today=TODAY)
    assert not year_plausible(2028, today=TODAY)
    assert not year_plausible(2100, today=TODAY)


def test_implausible_year_rejected_with_reason(sample, etl_source):
    raw = sample["records"][0]
    ok = {**raw, "date": "2027"}
    bad = {**raw, "date": "2100-01-15"}
    assert clean_record(ok, etl_source, formal=False, today=TODAY).related_year == 2027
    assert clean_record(bad, etl_source, formal=False, today=TODAY) is None
    result = clean_batch([ok, bad], etl_source, formal=False, today=TODAY)
    assert result.skipped == 1 and [item.reason for item in result.rejections] == ["implausible_date"]


def test_retire_implausible_years_only_public_rows(etl_database):
    with etl_database.transaction() as db:
        for oid, year in [(1, 2027), (2, 2028), (3, 2100)]:
            db.execute(
                "INSERT INTO out_output(id,output_type,title,related_year,date_precision,deleted,is_public,"
                "is_simulated,version,updated_at) VALUES(?,?,?,?,?,0,1,0,3,'2026-12-27 00:00:00')",
                (oid, "paper", f"title-{oid}", year, "year"))
    assert retire_implausible_years(etl_database, today=TODAY) == [2, 3]
    assert retire_implausible_years(etl_database, today=TODAY) == []
    with etl_database.transaction() as db:
        rows = {row["id"]: row for row in db.all("SELECT id,is_public,version FROM out_output")}
    assert (rows[1]["is_public"], rows[1]["version"]) == (1, 3)
    assert (rows[2]["is_public"], rows[2]["version"]) == (0, 4)
    assert (rows[3]["is_public"], rows[3]["version"]) == (0, 4)