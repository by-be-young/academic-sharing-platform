"""OpenAlex 二级领域（field）分类目录与关联补齐。

一级领域沿用 OpenAlex domain（OA-PHYS / OA-SOC / OA-LIFE / OA-HEALTH）作为成果主领域；
本模块把 OpenAlex 26 个 field 作为二级领域挂到对应一级领域下，并给已有成果补充
`out_output_field` 关联。关联补齐与归并同属 `etl.merge` 写入入口，不修改既有主领域。
"""
from typing import Callable, Iterable

from etl.dedup import digest
from etl.merge.database import Database

TAXONOMY = "openalex-v1"

# 代码 -> (中文名称, 所属一级领域代码)；与 OpenAlex fields 官方 ID 一一对应。
OPENALEX_SECONDARY_FIELDS: dict[str, tuple[str, str]] = {
    "OA-F11": ("农业与生物科学", "OA-LIFE"),
    "OA-F12": ("艺术与人文", "OA-SOC"),
    "OA-F13": ("生物化学、遗传学与分子生物学", "OA-LIFE"),
    "OA-F14": ("商业、管理与会计", "OA-SOC"),
    "OA-F15": ("化学工程", "OA-PHYS"),
    "OA-F16": ("化学", "OA-PHYS"),
    "OA-F17": ("计算机科学", "OA-PHYS"),
    "OA-F18": ("决策科学", "OA-SOC"),
    "OA-F19": ("地球与行星科学", "OA-PHYS"),
    "OA-F20": ("经济学、计量经济学与金融", "OA-SOC"),
    "OA-F21": ("能源", "OA-PHYS"),
    "OA-F22": ("工程", "OA-PHYS"),
    "OA-F23": ("环境科学", "OA-PHYS"),
    "OA-F24": ("免疫学与微生物学", "OA-LIFE"),
    "OA-F25": ("材料科学", "OA-PHYS"),
    "OA-F26": ("数学", "OA-PHYS"),
    "OA-F27": ("医学", "OA-HEALTH"),
    "OA-F28": ("神经科学", "OA-LIFE"),
    "OA-F29": ("护理", "OA-HEALTH"),
    "OA-F30": ("药理学、毒理学与药剂学", "OA-LIFE"),
    "OA-F31": ("物理学与天文学", "OA-PHYS"),
    "OA-F32": ("心理学", "OA-SOC"),
    "OA-F33": ("社会科学（二级）", "OA-SOC"),
    "OA-F34": ("兽医学", "OA-HEALTH"),
    "OA-F35": ("口腔医学", "OA-HEALTH"),
    "OA-F36": ("健康相关专业", "OA-HEALTH"),
}

OPENALEX_DOMAIN_NAMES: dict[str, str] = {
    "OA-LIFE": "生命科学",
    "OA-PHYS": "物理科学",
    "OA-HEALTH": "健康科学",
    "OA-SOC": "社会科学",
}


def _identifier(*parts: object) -> int:
    return int(digest(parts)[:15], 16) + 1


def seed_secondary_fields(database: Database, taxonomy_version: str = TAXONOMY) -> int:
    """登记 4 个一级领域与 26 个二级领域；返回新增或更新的二级领域条数。"""
    changed = 0
    with database.transaction() as session:
        domain_ids: dict[str, int] = {}
        for code, name in OPENALEX_DOMAIN_NAMES.items():
            row = session.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                              (code, taxonomy_version))
            if row is None:
                field_id = _identifier("field", taxonomy_version, code)
                session.execute(
                    "INSERT INTO sch_field (id,code,name,taxonomy_version,depth,parent_id) VALUES (?,?,?,?,?,?)",
                    (field_id, code, name, taxonomy_version, 1, None),
                )
            else:
                field_id = int(row["id"])
                session.execute("UPDATE sch_field SET depth=1,parent_id=NULL WHERE id=?", (field_id,))
            domain_ids[code] = field_id
        for code, (name, parent_code) in OPENALEX_SECONDARY_FIELDS.items():
            parent_id = domain_ids[parent_code]
            row = session.one("SELECT id,name,parent_id,depth FROM sch_field WHERE code=? AND taxonomy_version=?",
                              (code, taxonomy_version))
            if row is None:
                session.execute(
                    "INSERT INTO sch_field (id,code,name,taxonomy_version,depth,parent_id) VALUES (?,?,?,?,?,?)",
                    (_identifier("field", taxonomy_version, code), code, name, taxonomy_version, 2, parent_id),
                )
                changed += 1
            elif row["name"] != name or int(row["parent_id"] or 0) != parent_id or int(row["depth"] or 0) != 2:
                session.execute("UPDATE sch_field SET name=?,depth=2,parent_id=? WHERE id=?",
                                (name, parent_id, int(row["id"])))
                changed += 1
    return changed


def enrich_secondary_fields(
    database: Database,
    pairs: Iterable[tuple[str, str]],
    *,
    source_id: int = 9401,
    taxonomy_version: str = TAXONOMY,
    batch_size: int = 1000,
    on_progress: Callable[[dict[str, int]], None] | None = None,
) -> dict[str, int]:
    """按 (OpenAlex 作品 ID, 二级领域代码) 为已有 OpenAlex 成果补充非主领域关联。

    只新增缺失的 `out_output_field` 行，不删除也不改写既有主领域；重复运行幂等。
    """
    items = list(pairs)
    field_ids: dict[str, int] = {}
    with database.transaction() as session:
        for row in session.all("SELECT id,code FROM sch_field WHERE taxonomy_version=?", (taxonomy_version,)):
            field_ids[row["code"]] = int(row["id"])
    missing_codes = sorted({code for _, code in items if code not in field_ids})
    if missing_codes:
        raise ValueError("二级领域字典未发布到事实库: " + ",".join(missing_codes))

    stats = {"pairs": 0, "inserted": 0, "existing": 0, "missing_output": 0, "invalid": 0}
    batch: list[tuple[str, str]] = []

    def flush(items: list[tuple[str, str]]) -> None:
        if not items:
            return
        by_external = dict(items)
        stats["pairs"] += len(items)
        with database.transaction() as session:
            params = tuple(by_external)
            marks = ",".join("?" for _ in params)
            rows = session.all(
                "SELECT os.output_id, r.external_id FROM out_output_source os "
                "JOIN out_source_ref r ON r.id=os.source_ref_id "
                "JOIN out_output o ON o.id=os.output_id "
                "WHERE r.source_id=? AND r.external_id IN (" + marks + ") "
                "AND o.deleted=0 AND o.merged_into IS NULL AND o.is_simulated=0",
                (source_id, *params),
            )
            for row in rows:
                output_id = int(row["output_id"])
                code = by_external[row["external_id"]]
                field_id = field_ids[code]
                seen = session.one(
                    "SELECT 1 AS n FROM out_output_field WHERE output_id=? AND field_id=?",
                    (output_id, field_id),
                )
                if seen:
                    stats["existing"] += 1
                    continue
                session.execute(
                    "INSERT INTO out_output_field (output_id,field_id,taxonomy_version,is_primary) VALUES (?,?,?,?)",
                    (output_id, field_id, taxonomy_version, 0),
                )
                stats["inserted"] += 1
            stats["missing_output"] += len(items) - len(rows)
        if on_progress is not None:
            on_progress(stats)

    for external_id, code in items:
        if not isinstance(external_id, str) or not external_id:
            stats["invalid"] += 1
            continue
        batch.append((external_id, code))
        if len(batch) >= batch_size:
            flush(batch)
            batch = []
    flush(batch)
    return stats