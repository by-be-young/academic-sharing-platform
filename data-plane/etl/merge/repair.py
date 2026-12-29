"""按日期可信规则下架元数据异常年份成果：事实库唯一写入口内的数据维护操作。"""
from datetime import date, datetime, timezone

from etl.clean import max_plausible_year
from etl.merge.database import Database


def _now() -> str:
    return datetime.now(timezone.utc).replace(tzinfo=None).isoformat(sep=" ", timespec="microseconds")


def retire_implausible_years(db: Database, *, today: date | None = None) -> list[int]:
    """把年份超过可信上限的公开成果置为不公开并递增版本，返回受影响成果标识。

    只改 out_output 的 is_public/version/updated_at，保留来源与关系行以便追溯；
    索引投影读到 is_public=0 后写为 tombstone，统计快照随发布自然排除。
    """
    limit = max_plausible_year(today)
    now = _now()
    with db.transaction() as session:
        rows = session.all(
            "SELECT id FROM out_output WHERE related_year>? AND is_public=1 AND deleted=0"
            " AND merged_into IS NULL ORDER BY id", (limit,))
        ids = [int(row["id"]) for row in rows]
        for output_id in ids:
            session.execute(
                "UPDATE out_output SET is_public=0, version=version+1, updated_at=? WHERE id=?",
                (now, output_id))
    return ids