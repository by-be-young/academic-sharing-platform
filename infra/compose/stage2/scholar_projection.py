"""从有效认领记录与公开档案发布检索所需的学者投影，仅用于单节点编排。"""
import json
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path

from etl.index.elasticsearch import Elasticsearch, EsError
from etl.merge.database import Database


def publish():
    es = Elasticsearch.from_env()
    template = json.loads(Path("scholars.json").read_text(encoding="utf8"))["template"]
    template["settings"]["number_of_replicas"] = 0
    # 发布前保留旧别名，避免读到部分投影。开发项目的中断重试复用未发布的新版本。
    template.pop("aliases")
    try:
        previous = list(es.request("GET", "/_alias/asp_scholars"))
    except EsError as exc:
        if exc.status != 404:
            raise
        previous = []
    if len(previous) > 1 or any(not name.startswith("asp_scholars_v") for name in previous):
        raise RuntimeError("学者别名状态异常")
    version = int(previous[0].split("_v")[-1]) + 1 if previous else 1
    target = f"asp_scholars_v{version}"
    try:
        es.request("PUT", "/" + target, template)
    except EsError as exc:
        if exc.body.get("error", {}).get("type") != "resource_already_exists_exception":
            raise
    with Database.from_env().transaction() as db:
        rows = db.all("""SELECT s.id, s.display_name, s.name_norm, EXISTS(SELECT 1 FROM clm_portal_grant g
                         WHERE g.scholar_id=s.id AND g.revoked_at IS NULL) AS claimed
                         FROM sch_scholar s ORDER BY s.id""")
        institutions = defaultdict(list)
        for row in db.all("""SELECT si.scholar_id, i.id, i.name FROM sch_scholar_institution si
                              JOIN sch_institution i ON i.id=si.institution_id
                              ORDER BY si.scholar_id, i.id"""):
            institutions[str(row["scholar_id"])].append((str(row["id"]), row["name"]))
        fields = defaultdict(list)
        for row in db.all("""SELECT sf.scholar_id, f.code FROM sch_scholar_field sf
                              JOIN sch_field f ON f.id=sf.field_id
                              ORDER BY sf.scholar_id, f.code"""):
            fields[str(row["scholar_id"])].append(row["code"])
        stats = {}
        try:
            for row in db.all("""SELECT a.scholar_id, COUNT(DISTINCT o.id) AS output_count,
                                        COALESCE(SUM(COALESCE(p.citation_count, 0)), 0) AS citation_sum
                                   FROM out_output_author a
                                   JOIN out_output o ON o.id=a.output_id
                                     AND o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL
                                   LEFT JOIN out_paper p ON p.output_id=o.id
                                  GROUP BY a.scholar_id"""):
                stats[str(row["scholar_id"])] = (int(row["output_count"]), int(row["citation_sum"]))
        except Exception:
            stats = {}
    updated = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")
    for row in rows:
        sid = str(row["id"])
        inst = institutions.get(sid, [])
        doc = {
            "scholar_id": sid,
            "name": row["display_name"],
            "name_pinyin": row["name_norm"] or row["display_name"],
            "claim_status": "claimed" if row["claimed"] else "unclaimed",
            "institution_id": [item[0] for item in inst],
            "institution_name": [item[1] for item in inst if item[1]],
            "field_codes": fields.get(sid, []),
            "updated_at": updated,
        }
        if sid in stats:
            doc["output_count"], doc["citation_sum"] = stats[sid]
        es.request("PUT", f"/{target}/_doc/{sid}", doc)
    es.request("POST", f"/{target}/_refresh")
    if es.request("GET", f"/{target}/_count")["count"] != len(rows):
        raise RuntimeError("学者投影计数不一致")
    actions = [{"remove": {"index": old, "alias": "asp_scholars"}} for old in previous]
    actions.append({"add": {"index": target, "alias": "asp_scholars"}})
    es.request("POST", "/_aliases", {"actions": actions})
    print("asp_scholars", target, len(rows), flush=True)


if __name__ == "__main__":
    publish()