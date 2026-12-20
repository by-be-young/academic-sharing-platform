"""从有效认领记录发布检索所需的最小学者投影，仅用于 B 组单节点编排。"""
import json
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
        rows = db.all("""SELECT s.id, EXISTS(SELECT 1 FROM clm_portal_grant g
                         WHERE g.scholar_id=s.id AND g.revoked_at IS NULL) AS claimed
                         FROM sch_scholar s ORDER BY s.id""")
    for row in rows:
        sid = str(row["id"])
        es.request("PUT", f"/{target}/_doc/{sid}", {
            "scholar_id": sid, "claim_status": "claimed" if row["claimed"] else "unclaimed"})
    es.request("POST", f"/{target}/_refresh")
    if es.request("GET", f"/{target}/_count")["count"] != len(rows):
        raise RuntimeError("认领投影计数不一致")
    actions = [{"remove": {"index": old, "alias": "asp_scholars"}} for old in previous]
    actions.append({"add": {"index": target, "alias": "asp_scholars"}})
    es.request("POST", "/_aliases", {"actions": actions})
    print("asp_scholars", target, len(rows), flush=True)


if __name__ == "__main__":
    publish()
