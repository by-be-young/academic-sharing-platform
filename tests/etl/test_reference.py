"""merge 参考数据登记入口：领域字典与机构别名幂等写入，批量导入不再直写业务表。"""
from etl.merge import identifier
from etl.merge.reference import seed_reference_data

TAXONOMY = "openalex-v1"


def test_seed_reference_data_is_idempotent(etl_database):
    norm = "pekinguniversity"
    institution_id = identifier("institution", "name", norm)
    fields = {"OA-PHYS": "物理科学", "OA-LIFE": "生命科学"}
    aliases = {norm: {"id": institution_id, "name": "Peking University", "country": "CN"}}

    first = seed_reference_data(etl_database, fields, aliases, taxonomy_version=TAXONOMY)
    second = seed_reference_data(etl_database, fields, aliases, taxonomy_version=TAXONOMY)

    assert first == {"fields": 2, "institutions": 1}
    assert second == {"fields": 0, "institutions": 0}
    with etl_database.transaction() as db:
        codes = {row["code"]: row["name"] for row in db.all(
            "SELECT code,name FROM sch_field WHERE taxonomy_version=?", (TAXONOMY,))}
        assert codes == fields
        institution = db.one("SELECT id,name,name_norm FROM sch_institution WHERE id=?", (institution_id,))
        assert institution["name"] == "Peking University" and institution["name_norm"] == norm
        assert db.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                      ("OA-PHYS", TAXONOMY))["id"] == identifier("field", TAXONOMY, "OA-PHYS")


def test_real_import_only_delegates_business_writes():
    """批量导入脚本自身不包含业务表写入语句。"""
    from pathlib import Path

    source = (Path(__file__).resolve().parents[2] / "data-plane/bulk/real_production_import.py").read_text(
        encoding="utf-8")
    for table in ("sch_field", "sch_institution"):
        assert f"INSERT INTO {table}" not in source and f"UPDATE {table}" not in source