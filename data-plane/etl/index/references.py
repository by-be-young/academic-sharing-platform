"""发布成果读接口所需的公开参考名称和来源许可快照。"""
import argparse
import json
import os
from datetime import datetime, timezone
from pathlib import Path
from tempfile import NamedTemporaryFile
from typing import Any

from etl.merge.database import Database, Session


def snapshot(session: Session) -> dict[str, Any]:
    """只导出公开成果引用的字段和认领展示状态，不导出账号或授权详情。"""
    scholars = session.all("""
        SELECT s.id, s.display_name,
               EXISTS (SELECT 1 FROM clm_portal_grant g
                         WHERE g.scholar_id=s.id AND g.revoked_at IS NULL) AS claimed
          FROM sch_scholar s
         WHERE s.id IN (
               SELECT a.scholar_id FROM out_output_author a JOIN out_output o ON o.id=a.output_id
                WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL
               UNION
               SELECT p.principal_id FROM out_project p JOIN out_output o ON o.id=p.output_id
                WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL)
         ORDER BY s.id
    """)
    institutions = session.all("""
        SELECT i.id, i.name FROM sch_institution i
         WHERE i.id IN (
               SELECT ai.institution_id FROM out_output_author_institution ai
                 JOIN out_output_author a ON a.id=ai.author_id JOIN out_output o ON o.id=a.output_id
                WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL
               UNION
               SELECT p.institution_id FROM out_project p JOIN out_output o ON o.id=p.output_id
                WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL
               UNION
               SELECT a.institution_id FROM out_award a JOIN out_output o ON o.id=a.output_id
                WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL)
         ORDER BY i.id
    """)
    fields = session.all("""
        SELECT DISTINCT f.id, f.name FROM sch_field f JOIN out_output_field l ON l.field_id=f.id
          JOIN out_output o ON o.id=l.output_id
         WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL ORDER BY f.id
    """)
    sources = session.all("""
        SELECT DISTINCT c.id, c.license, c.permission_status
          FROM col_source c JOIN out_source_ref r ON r.source_id=c.id
          JOIN out_output_source l ON l.source_ref_id=r.id JOIN out_output o ON o.id=l.output_id
         WHERE o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL ORDER BY c.id
    """)
    return {
        "schemaVersion": 1,
        "dataAsOf": datetime.now(timezone.utc).isoformat(),
        "references": {
            "scholars": {
                str(row["id"]): {
                    "name": row["display_name"],
                    "claimState": "claimed" if row["claimed"] else "unclaimed",
                }
                for row in scholars
            },
            "institutions": {str(row["id"]): row["name"] for row in institutions},
            "fields": {str(row["id"]): row["name"] for row in fields},
            "sourceLicenses": {
                str(row["id"]): row["license"] for row in sources if row["license"] is not None
            },
            "approvedSources": {
                str(row["id"]): row["permission_status"] == "approved" for row in sources
            },
        },
    }


def publish(database: Database, target: Path) -> None:
    """在同一事实快照取数，再原子替换文件供成果服务读取。"""
    with database.transaction() as session:
        publish_snapshot(session, target)


def publish_snapshot(session: Session, target: Path) -> None:
    """调用者持有数据面事务锁，较早的快照不会覆盖较新的一次发布。"""
    public_refs = snapshot(session)
    temporary: Path | None = None
    try:
        with NamedTemporaryFile("w", encoding="utf-8", dir=target.parent, delete=False) as output:
            temporary = Path(output.name)
            json.dump(public_refs, output, ensure_ascii=False, separators=(",", ":"))
            output.write("\n")
        os.chmod(temporary, 0o644)
        os.replace(temporary, target)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    publish(Database.from_env(), args.output)


if __name__ == "__main__":
    main()
