"""管理服务的本地事务入口。按预览重算，写后重读不一致即回滚。"""
import json
import os
import sys
from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4

from etl.clean import title_normalize
from etl.events import OutputEvent
from etl.merge import Conflict, digest, identifier, json_text, now
from etl.merge.database import Database, Session


def check(condition: object) -> None:
    if not condition:
        raise Conflict("治理依据或实际影响已变化")


def output(db: Session, oid: int) -> dict:
    row = db.one("""SELECT id,output_type,title,title_norm,content_hash,merged_into,deleted,version
                    FROM out_output WHERE id=?""" + (" FOR UPDATE" if db.mysql else ""), (oid,))
    if not row:
        raise Conflict("成果不存在")
    return row


def relations(db: Session, oid: int) -> tuple[list[str], list[str]]:
    authors = db.all("SELECT DISTINCT scholar_id FROM out_output_author WHERE output_id=? ORDER BY scholar_id", (oid,))
    refs = db.all("""SELECT DISTINCT r.source_id FROM out_output_source s JOIN out_source_ref r ON r.id=s.source_ref_id
                     WHERE s.output_id=? ORDER BY r.source_id""", (oid,))
    return [str(r["scholar_id"]) for r in authors], [str(r["source_id"]) for r in refs]


def snapshot(row: dict, authors: list[str], sources: list[str], target: dict | None) -> dict:
    return {"id": str(row["id"]), "version": row["version"], "deleted": bool(row["deleted"]),
            "mergedInto": str(row["merged_into"]) if row["merged_into"] else None,
            "digest": digest([row, authors, sources, target])}


def govern(db: Session, req: dict) -> dict:
    item, change = req["item"], req["change"]
    check(item["id"].isdecimal() and item["objectId"].isdecimal())
    oid, action = int(item["objectId"]), change["action"]
    key = req.get("key")
    if key:
        prior = db.one("SELECT * FROM gov_governance_action WHERE idempotency_key=?", (key,))
        if prior:
            check(str(prior["item_id"]) == item["id"] and prior["preview_id"] == req["preview"]
                  and str(prior["executed_by"]) == req["actor"] and prior["result"] == "applied")
            return {"auditId": str(prior["audit_id"]), "impact": req["expected"]}
    task = db.one("SELECT * FROM gov_governance_item WHERE id=?" + (" FOR UPDATE" if db.mysql else ""), (item["id"],))
    check(task and task["status"] == "pending" and task["version"] == item["version"] == change["version"]
          and task["object_type"] == "output" and task["object_id"] == oid
          and task["evidence_ref"] == item["evidence"]["referenceId"])
    before = output(db, oid)
    public = bool(db.one("SELECT is_public FROM out_output WHERE id=?", (oid,))["is_public"])
    after = dict(before, version=before["version"] + 1)
    authors, sources = relations(db, oid)
    target = None
    if action == "merge":
        check(not before["deleted"] and not before["merged_into"] and (change["targetId"] or "").isdecimal())
        target = output(db, int(change["targetId"]))
        check(target["id"] != oid and not target["deleted"] and not target["merged_into"]
              and target["output_type"] == before["output_type"])
        after.update(merged_into=target["id"], deleted=1)
    elif action == "correct":
        # 纠错说明是自由文本。只接受已审核、绑定成果且基于当前版本的显式证据。
        evidence = req["corrections"].get(task["evidence_ref"])
        check(evidence and evidence.get("outputId") == str(oid) and evidence.get("approved") is True
              and evidence.get("version") == before["version"] and not before["deleted"])
        title = evidence["title"].strip() if isinstance(evidence.get("title"), str) else ""
        check(0 < len(title) <= 512 and title != before["title"])
        after.update(title=title, title_norm=title_normalize(title), content_hash=None)
    else:
        check(action == "restore")
        previous = db.one("SELECT * FROM gov_governance_action WHERE audit_id=? AND result='applied'",
                          (task["evidence_ref"],))
        check(previous and previous["before_value"] and str(oid) in json.loads(previous["affected_ids"])
              and json.loads(previous["after_value"]) == before)
        after = dict(json.loads(previous["before_value"]), version=before["version"] + 1)
        check(after["id"] == oid)
    impact = {"outputs": 1, "scholars": len(authors), "search": int(public), "ids": [str(oid)],
              "before": snapshot(before, authors, sources, target), "after": snapshot(after, authors, sources, target)}
    if not key:
        return {"impact": impact}
    check(req["expected"] == impact)
    updated = db.execute("""UPDATE out_output SET title=?,title_norm=?,content_hash=?,merged_into=?,deleted=?,version=?
                            WHERE id=? AND version=?""", (after["title"], after["title_norm"], after["content_hash"],
                            after["merged_into"], after["deleted"], after["version"], oid, before["version"]))
    check(updated.rowcount == 1)
    stamp, audit = now(), identifier(uuid4().hex)
    actual = output(db, oid)
    check(actual == after and relations(db, oid) == (authors, sources))
    if impact["search"]:
        event = OutputEvent.model_validate({"eventId": uuid4().hex, "eventType": "output.ingested",
            "occurredAt": datetime.now(timezone.utc), "producer": "etl-merge", "traceId": req["trace"], "version": 1,
            "payload": {"outputId": str(oid), "outputVersion": after["version"], "type": after["output_type"],
                        "scholarIds": authors, "sourceIds": sources, "change": "removed" if after["deleted"] else "updated"}})
        db.execute("""INSERT INTO evt_outbox(event_id,aggregate_type,aggregate_id,aggregate_version,event_type,payload,created_at)
                      VALUES (?,'output',?,?,?,?,?)""", (event.eventId, str(oid), after["version"], event.eventType,
                                                         event.model_dump_json(), stamp))
        check(db.one("SELECT COUNT(*) AS n FROM evt_outbox WHERE event_id=?", (event.eventId,))["n"] == impact["search"])
    check(db.execute("""UPDATE gov_governance_item SET status='applied',version=version+1,decided_by=?,decided_at=?
                        WHERE id=? AND version=? AND status='pending'""",
                     (req["actor"], stamp, item["id"], item["version"])).rowcount == 1)
    db.execute("""INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,detail,
                  before_value,after_value,result,created_at) VALUES (?,?,'account',?,?,'governance',?,
                  'difference=0',?,?,'success',?)""", (audit, req["trace"], req["actor"], "governance." + action,
                  item["id"], json_text(impact["before"]), json_text(impact["after"]), stamp))
    db.execute("""INSERT INTO gov_governance_action(id,item_id,action_code,idempotency_key,preview_id,preview_version,
                  affected_outputs,affected_scholars,affected_search,affected_ids,before_value,after_value,result,
                  audit_id,executed_by,executed_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,'applied',?,?,?)""",
               (identifier(uuid4().hex), item["id"], action, key, req["preview"], item["version"], 1, len(authors),
                impact["search"], json_text(impact["ids"]), json_text(before), json_text(actual), audit, req["actor"], stamp))
    return {"auditId": str(audit), "impact": impact}


if __name__ == "__main__":
    request = json.load(sys.stdin)
    if request["change"]["action"] == "correct":
        evidence_file = os.getenv("ASP_ADMIN_CORRECTIONS")
        request["corrections"] = json.loads(Path(evidence_file).read_text(encoding="utf8")) if evidence_file else {}
    path = os.getenv("ASP_ADMIN_ETL_SQLITE")
    database = Database(Path(path)) if path else Database.from_env()
    try:
        with database.transaction() as session:
            result = govern(session, request)
        print(json_text(result))
    except Conflict:
        sys.exit(9)
