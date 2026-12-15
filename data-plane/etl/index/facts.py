"""在 ETL 事实事务中生成符合冻结 Mapping 的公开成果文档。"""
import json
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any, Iterator

from etl.merge.database import Session


@dataclass(frozen=True)
class Projection:
    output_id: str
    version: int
    document: dict[str, Any]


def tombstone(output_id: str, version: int, output_type: str, updated_at: str | None = None) -> Projection:
    """保留版本水位，避免 Elasticsearch 删除版本过期后旧事件重建文档。"""
    document = {"output_id": output_id, "output_type": output_type, "is_deleted": True}
    if updated_at is not None:
        document["updated_at"] = updated_at
    return Projection(output_id, version, document)


def load(db: Session, output_id: int) -> Projection | None:
    fact = db.one("SELECT * FROM out_output WHERE id=?", (output_id,))
    if fact is None:
        return None
    key = str(output_id)
    output_type, version = fact["output_type"], fact["version"]
    updated = fact.get("updated_at")
    updated_at = updated.replace(tzinfo=timezone.utc).isoformat() if isinstance(updated, datetime) else updated
    if not fact["is_public"] or fact["deleted"]:
        return tombstone(key, version, output_type, updated_at)

    if fact["merged_into"] is not None:
        merged = {"output_id": key, "output_type": output_type, "merged_into": str(fact["merged_into"])}
        if updated_at is not None:
            merged["updated_at"] = updated_at
        return Projection(key, version, merged)
    authors = db.all("""
        SELECT a.scholar_id,s.display_name,a.author_order,i.id AS institution_id,i.name AS institution_name
          FROM out_output_author a JOIN sch_scholar s ON s.id=a.scholar_id
          LEFT JOIN out_output_author_institution ai ON ai.author_id=a.id
          LEFT JOIN sch_institution i ON i.id=ai.institution_id
         WHERE a.output_id=?
         ORDER BY a.author_order IS NULL,a.author_order,a.scholar_id,a.id,i.id
        """, (output_id,))
    fields = db.all("""
        SELECT f.code,ofl.is_primary,ofl.taxonomy_version
          FROM out_output_field ofl JOIN sch_field f ON f.id=ofl.field_id AND f.taxonomy_version=ofl.taxonomy_version
         WHERE ofl.output_id=? ORDER BY f.code
        """, (output_id,))
    sources = db.all("""
        SELECT r.source_id,r.source_url FROM out_output_source os
          JOIN out_source_ref r ON r.id=os.source_ref_id WHERE os.output_id=? ORDER BY r.id
        """, (output_id,))

    precision, year, month = fact["date_precision"], fact["related_year"], fact["related_month"]
    match precision:
        case "day":
            date = str(fact["related_date"])
        case "month":
            date = f"{year:04d}-{month:02d}"
        case "year":
            date = f"{year:04d}"
        case "unknown":
            date = None
        case _:
            raise ValueError(f"成果日期精度无效 {key}")
    primary = next((field for field in fields if field["is_primary"]), None)
    doc = {
        "output_id": key, "output_type": output_type, "title": fact["title"], "is_deleted": False,
        "content_hash": fact["content_hash"], "is_mock": bool(fact["is_simulated"]),
        "publish_date": date, "publish_year": year, "date_precision": precision,
        "authors": [dict(scholar_id=str(a["scholar_id"]), name=a["display_name"], order=a["author_order"],
                         institution_id=str(a["institution_id"]) if a["institution_id"] is not None else None,
                         affiliation_raw=a["institution_name"]) for a in authors],
        "author_names_text": sorted({a["display_name"] for a in authors}),
        "institution_ids": sorted({str(a["institution_id"]) for a in authors if a["institution_id"] is not None}),
        "field_codes": [field["code"] for field in fields] + ([] if primary else ["UNCLASSIFIED"]),
        "primary_field_code": primary["code"] if primary else None,
        "field_version": primary["taxonomy_version"] if primary else None, "is_unclassified": primary is None,
        "source_ids": sorted({str(source["source_id"]) for source in sources}),
        "source_urls": sorted({source["source_url"] for source in sources if source["source_url"]}),
    }
    if updated_at is not None:
        doc["updated_at"] = updated_at
    if output_type == "paper":
        paper = db.one("SELECT venue,abstract,keywords,citation_count FROM out_paper WHERE output_id=?", (output_id,))
        if paper is None:
            raise ValueError(f"论文事实缺少类型扩展 {key}")
        keywords = paper.pop("keywords")
        keywords = json.loads(keywords) if isinstance(keywords, str) else keywords
        doc.update(paper, keywords=keywords, keywords_text=keywords)
    return Projection(key, version, doc)


def batches(db: Session, batch_size: int) -> Iterator[list[Projection]]:
    """按事实主键分页，在同一事务下供回填及对账使用。"""
    rows = db.all("SELECT id FROM out_output ORDER BY id LIMIT ?", (batch_size,))
    while rows:
        batch = [load(db, row["id"]) for row in rows]
        if any(item is None for item in batch):
            raise RuntimeError("成果事实在重建快照中消失")
        yield [item for item in batch if item is not None]
        rows = db.all("SELECT id FROM out_output WHERE id>? ORDER BY id LIMIT ?", (rows[-1]["id"], batch_size))
