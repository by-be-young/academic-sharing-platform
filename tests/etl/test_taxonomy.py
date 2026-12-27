"""OpenAlex 二级领域目录与关联补齐：层级、幂等、保留原主领域。"""
from bulk.openalex_secondary import openalex_page_paths
from etl.merge import Merger
from etl.merge.taxonomy import (
    OPENALEX_SECONDARY_FIELDS,
    TAXONOMY,
    enrich_secondary_fields,
    seed_secondary_fields,
)
from etl.models import Receipt


def test_secondary_field_catalog_and_backfill(etl_database, etl_records):
    record = etl_records[0]
    Merger(etl_database, formal=False).apply([record], Receipt(
        event_id="taxonomy-event", task_id="taxonomy-task", shard_id="taxonomy-shard", trace_id="trace"))
    with etl_database.transaction() as db:
        db.execute("UPDATE out_output SET is_simulated=0")
        output_id = db.one("SELECT id FROM out_output")["id"]

    assert len(OPENALEX_SECONDARY_FIELDS) == 26
    assert seed_secondary_fields(etl_database, TAXONOMY) == 26
    with etl_database.transaction() as db:
        fields = {row["code"]: row for row in db.all(
            "SELECT id,code,name,depth,parent_id FROM sch_field WHERE taxonomy_version=?", (TAXONOMY,))}
        assert fields["OA-PHYS"]["depth"] == 1 and fields["OA-PHYS"]["parent_id"] is None
        assert fields["OA-F17"]["depth"] == 2
        assert fields["OA-F17"]["parent_id"] == fields["OA-PHYS"]["id"]
        assert fields["OA-F17"]["name"] == "计算机科学"
        db.execute("INSERT INTO out_output_field (output_id,field_id,taxonomy_version,is_primary) VALUES (?,?,?,?)",
                   (output_id, fields["OA-PHYS"]["id"], TAXONOMY, 1))
    domain_id = fields["OA-PHYS"]["id"]

    stats = enrich_secondary_fields(
        etl_database, [(record.external_id, "OA-F17")], source_id=record.source_id, taxonomy_version=TAXONOMY)
    assert stats["inserted"] == 1 and stats["existing"] == 0 and stats["missing_output"] == 0

    with etl_database.transaction() as db:
        rows = db.all(
            "SELECT f.code, f.depth, f.parent_id, l.is_primary FROM out_output_field l "
            "JOIN sch_field f ON f.id=l.field_id WHERE l.output_id=? ORDER BY f.code", (output_id,))
    assert [(r["code"], r["is_primary"]) for r in rows] == [("OA-F17", 0), ("OA-PHYS", 1)]
    assert rows[0]["depth"] == 2 and rows[0]["parent_id"] == domain_id

    again = enrich_secondary_fields(
        etl_database, [(record.external_id, "OA-F17")], source_id=record.source_id, taxonomy_version=TAXONOMY)
    assert again["inserted"] == 0 and again["existing"] == 1
    assert seed_secondary_fields(etl_database, TAXONOMY) == 0


def test_openalex_page_paths_sort_numerically(tmp_path):
    raw = tmp_path / "raw" / "openalex"
    raw.mkdir(parents=True)
    for name in ("page-1000.json", "page-101.json", "page-099.json", "page-999.json"):
        (raw / name).write_text("{}", encoding="utf-8")
    assert [path.name for path in openalex_page_paths(tmp_path)] == [
        "page-099.json", "page-101.json", "page-999.json", "page-1000.json"]