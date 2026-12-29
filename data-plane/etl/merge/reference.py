"""真实来源参考数据登记：领域字典与机构别名经 merge 入口幂等落库。

真实数据批量导入（`data-plane/bulk/real_production_import.py`）按数据源字典登记
一级领域与 OpenAlex 机构别名；业务表写入只能位于 `etl.merge`，因此这些语句集中
在本模块，调用方只传字典与别名映射，不直接拼写 INSERT。
"""
from typing import Any, Mapping

from etl.merge import identifier
from etl.merge.database import Database


def seed_reference_data(
    database: Database,
    fields: Mapping[str, str],
    aliases: Mapping[str, Mapping[str, Any]],
    *,
    taxonomy_version: str,
) -> dict[str, int]:
    """幂等登记领域代码与机构别名，返回本次新增的领域数、机构数。

    领域以 (code, taxonomy_version) 判重，MySQL 写入 depth=1；机构别名以主键 id 判重，
    已有记录不覆盖。两次登记共用一个事务，与原有批量导入行为一致。
    """
    inserted_fields = 0
    inserted_institutions = 0
    with database.transaction() as session:
        for code, name in fields.items():
            if session.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                           (code, taxonomy_version)) is not None:
                continue
            if database.mysql:
                session.execute(
                    "INSERT INTO sch_field (id,code,name,taxonomy_version,depth) VALUES (?,?,?,?,?)",
                    (identifier("field", taxonomy_version, code), code, name, taxonomy_version, 1),
                )
            else:
                session.execute(
                    "INSERT INTO sch_field (id,code,name,taxonomy_version) VALUES (?,?,?,?)",
                    (identifier("field", taxonomy_version, code), code, name, taxonomy_version),
                )
            inserted_fields += 1
        for norm, meta in aliases.items():
            if session.one("SELECT id FROM sch_institution WHERE id=?", (meta["id"],)) is not None:
                continue
            if database.mysql:
                session.execute(
                    "INSERT INTO sch_institution (id,name,name_norm,country_code) VALUES (?,?,?,?)",
                    (meta["id"], str(meta["name"])[:255], str(norm)[:255], meta.get("country")),
                )
            else:
                session.execute(
                    "INSERT INTO sch_institution (id,name,name_norm) VALUES (?,?,?)",
                    (meta["id"], str(meta["name"])[:255], str(norm)[:255]),
                )
            inserted_institutions += 1
    return {"fields": inserted_fields, "institutions": inserted_institutions}