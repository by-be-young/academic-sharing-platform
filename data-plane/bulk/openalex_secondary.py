"""从已缓存 OpenAlex 原始分页补齐二级领域（field）关联。

不重新抓取网络数据，不修改已有主领域；通过 `etl.merge.taxonomy` 写入
`sch_field` 目录与 `out_output_field` 非主关联，可重复执行。
"""
import argparse
import json
import re
import tempfile
from pathlib import Path

from etl.merge.database import Database
from etl.merge.taxonomy import (
    OPENALEX_SECONDARY_FIELDS,
    TAXONOMY,
    enrich_secondary_fields,
    seed_secondary_fields,
)

OPENALEX_FIELD_ID = re.compile(r"^https?://openalex\.org/fields/(\d+)$")


def openalex_page_paths(work_dir: Path) -> list[Path]:
    """按数值页码排序分页文件，兼容超过 999 页后的四位页码。"""
    def page_number(path: Path) -> int:
        match = re.fullmatch(r"page-(\d+)\.json", path.name)
        return int(match.group(1)) if match else 10**9
    return sorted((work_dir / "raw" / "openalex").glob("page-*.json"), key=page_number)


def secondary_field_code(work: dict) -> str | None:
    """取 primary_topic.field 的 OpenAlex field；缺失时回退首个 topics[].field。"""
    candidates = []
    primary = work.get("primary_topic")
    if isinstance(primary, dict):
        candidates.append(primary)
    topics = work.get("topics")
    if isinstance(topics, list) and topics and isinstance(topics[0], dict):
        candidates.append(topics[0])
    for topic in candidates:
        field = topic.get("field")
        if not isinstance(field, dict):
            continue
        raw_id = field.get("id")
        if not isinstance(raw_id, str):
            continue
        match = OPENALEX_FIELD_ID.fullmatch(raw_id.strip())
        if not match:
            continue
        code = f"OA-F{match.group(1)}"
        if code in OPENALEX_SECONDARY_FIELDS:
            return code
    return None


def collect_pairs(pages: list[Path]) -> tuple[dict[str, str], int, int]:
    """读取 OpenAlex 原始分页，返回 作品ID->二级领域代码、缺二级码数、无效作品数。"""
    pairs: dict[str, str] = {}
    missing_code = 0
    invalid_work = 0
    for path in pages:
        payload = json.loads(path.read_text(encoding="utf-8"))
        for work in payload.get("results") or []:
            if not isinstance(work, dict):
                invalid_work += 1
                continue
            raw_id = work.get("id")
            if not isinstance(raw_id, str) or not raw_id.rstrip("/").split("/")[-1].startswith("W"):
                invalid_work += 1
                continue
            work_id = raw_id.rstrip("/").split("/")[-1]
            code = secondary_field_code(work)
            if code is None:
                missing_code += 1
                continue
            pairs[work_id] = code
    return pairs, missing_code, invalid_work


def main() -> int:
    parser = argparse.ArgumentParser(description="补齐 OpenAlex 二级领域关联")
    parser.add_argument("--work-dir", type=Path, default=Path(tempfile.gettempdir()) / "real-import")
    parser.add_argument("--batch-size", type=int, default=1000)
    parser.add_argument("--source-id", type=int, default=9401)
    args = parser.parse_args()

    pages = openalex_page_paths(args.work_dir)
    pairs, missing_code, invalid_work = collect_pairs(pages)
    db = Database.from_env()
    seeded = seed_secondary_fields(db, TAXONOMY)

    last = [0]

    def progress(stats: dict[str, int]) -> None:
        if stats["pairs"] - last[0] >= 10000 or stats["pairs"] >= len(pairs):
            last[0] = stats["pairs"]
            print(json.dumps({"stage": "secondary-fields", "pages": len(pages),
                              "catalog_changed": seeded, "source_pairs": len(pairs),
                              "missing_code": missing_code, "invalid_work": invalid_work,
                              **stats}, ensure_ascii=False), flush=True)

    stats = enrich_secondary_fields(
        db,
        pairs.items(),
        source_id=args.source_id,
        taxonomy_version=TAXONOMY,
        batch_size=args.batch_size,
        on_progress=progress,
    )
    print(json.dumps({"stage": "secondary-fields-done", "pages": len(pages),
                      "catalog_changed": seeded, "source_pairs": len(pairs),
                      "missing_code": missing_code, "invalid_work": invalid_work,
                      **stats}, ensure_ascii=False), flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())