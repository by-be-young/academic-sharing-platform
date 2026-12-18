"""管理端本地命令适配器。事实、动作、审计与发件箱在同一 merge 事务内提交。"""
import hashlib
import json
import os
import secrets
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from uuid import uuid4

from etl.clean import name_normalize
from etl.events import GovernanceEvent
from etl.merge.database import Database, Session


def encode(value: Any) -> str:
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


def digest(value: Any) -> str:
    return hashlib.sha256(encode(value).encode()).hexdigest()


def check(ok: Any) -> None:
    if not ok:
        raise ValueError("治理依据或版本已变化")


def output(db: Session, oid: int) -> dict:
    row = db.one("SELECT id,output_type,title,title_norm,content_hash,merged_into,version,is_public "
                 "FROM out_output WHERE id=? AND deleted=0" + (" FOR UPDATE" if db.mysql else ""), (oid,))
    check(row)
    return row


def authors(db: Session, oid: int) -> list[str]:
    rows = db.all("SELECT scholar_id FROM out_output_author WHERE output_id=? AND scholar_id IS NOT NULL "
                  "ORDER BY scholar_id" + (" FOR UPDATE" if db.mysql else ""), (oid,))
    return list(dict.fromkeys(str(row["scholar_id"]) for row in rows))


def inspect(db: Session, request: dict) -> tuple[dict, dict, dict, list[str]]:
    """结构化纠错仅接受经确认的标题，恢复仅接受原动作对应的最新版本。"""
    item, change = request["item"], request["change"]
    row = db.one("SELECT * FROM gov_governance_item WHERE id=?" + (" FOR UPDATE" if db.mysql else ""),
                 (int(item["id"]),))
    check(row and row["status"] == "pending" and row["object_type"] == "output"
          and str(row["object_id"]) == item["objectId"] and row["version"] == change["version"] == item["version"]
          and row["evidence_ref"] and row["evidence_ref"] == item["evidence"]["referenceId"])
    old = output(db, row["object_id"])
    new = dict(old)
    target = None
    action = change["action"]
    if action == "merge":
        target = output(db, int(change["targetId"]))
        check(target["id"] != old["id"] and not old["merged_into"] and not target["merged_into"]
              and old["output_type"] == target["output_type"])
        check(not db.one("SELECT id FROM out_output WHERE merged_into=?", (old["id"],)))
        new["merged_into"] = target["id"]
    elif action == "correct":
        note = json.loads(row["decision_note"] or "{}")
        check(not old["merged_into"] and note.get("approved") is True and note["version"] == old["version"]
              and str(note["outputId"]) == item["objectId"] and set(note["patch"]) == {"title"})
        title = note["patch"]["title"].strip()
        check(0 < len(title) <= 512 and title != old["title"])
        new.update(title=title, title_norm=name_normalize(title), content_hash=None)
    else:
        check(action == "restore")
        action_id = json.loads(row["decision_note"] or "{}")["actionId"]
        source = db.one("SELECT before_value,after_value FROM gov_governance_action WHERE id=? AND result='applied'",
                        (int(action_id),))
        check(source and json.loads(source["after_value"]) == old)
        new = json.loads(source["before_value"])
        check(new["id"] == old["id"])
    new["version"] = old["version"] + 1
    scholars = authors(db, old["id"])
    impact = dict(outputs=1, scholars=len(scholars), search=int(old["is_public"]),
                  ids=[str(old["id"])] + scholars,
                  before=dict(version=old["version"], digest=digest([old, target, row["decision_note"]])),
                  after=dict(version=new["version"], digest=digest(new)))
    return impact, old, new, scholars


def run(database: Database, req: dict) -> dict:
    item, change = req["item"], req["change"]
    with database.transaction() as db:
        if req["mode"] == "inspect":
            return {"impact": inspect(db, req)[0]}
        check(req["mode"] == "apply")
        key = digest([req["actor"], item["id"], req["key"]])
        previous = db.one("SELECT * FROM gov_governance_action WHERE idempotency_key=?", (key,))
        if previous:
            check(previous["preview_id"] == req["previewId"] and previous["result"] == "applied")
            expected = req["expected"]
            check(previous["action_code"] == change["action"] and previous["preview_version"] == change["version"]
                  and previous["affected_outputs"] == expected["outputs"]
                  and previous["affected_scholars"] == expected["scholars"]
                  and previous["affected_search"] == expected["search"]
                  and json.loads(previous["affected_ids"]) == expected["ids"]
                  and digest(json.loads(previous["after_value"])) == expected["after"]["digest"])
            return dict(impact=expected, auditId=str(previous["audit_id"]), difference=0)
        impact, old, new, scholars = inspect(db, req)
        check(impact == req["expected"])
        now = datetime.now(timezone.utc)
        utc = now.replace(tzinfo=None)
        actor = int(req["actor"])
        aid, action_id = secrets.randbits(62)+1, secrets.randbits(62)+1
        changed = db.execute("UPDATE out_output SET title=?,title_norm=?,content_hash=?,merged_into=?,version=? "
                             "WHERE id=? AND version=?", (new["title"],new["title_norm"],new["content_hash"],
                             new["merged_into"],new["version"],old["id"],old["version"]))
        check(changed.rowcount == 1)
        actual = output(db, old["id"])
        difference = sum(actual[k] != value for k, value in new.items())
        difference += int(authors(db, old["id"]) != scholars)
        check(difference == 0)
        check(db.execute("UPDATE gov_governance_item SET status='applied',version=version+1,decided_by=?,decided_at=? "
                         "WHERE id=? AND status='pending' AND version=?", (actor,utc,item["id"],item["version"])).rowcount == 1)
        db.execute("INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,detail,"
                   "before_value,after_value,result,created_at) VALUES(?,?,'account',?,?,'governance',?,?,?,?,'success',?)",
                   (aid,req["trace"],actor,"governance."+change["action"],item["id"],"difference=0",
                    encode({"version":old["version"]}),encode({"version":actual["version"]}),utc))
        db.execute("INSERT INTO gov_governance_action(id,item_id,action_code,idempotency_key,preview_id,preview_version,"
                   "affected_outputs,affected_scholars,affected_search,affected_ids,before_value,after_value,result,"
                   "audit_id,executed_by,executed_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,'applied',?,?,?)",
                   (action_id,item["id"],change["action"],key,req["previewId"],item["version"],1,len(scholars),
                    impact["search"],encode(impact["ids"]),encode(old),encode(actual),aid,actor,utc))
        payload = dict(governanceId=item["id"],governanceVersion=item["version"]+1,auditId=str(aid),
                       affectedOutputIds=[item["objectId"]],affectedScholarIds=scholars)
        event = dict(eventId=str(uuid4()),eventType="governance.applied",producer="admin",version=1,
                     occurredAt=now.isoformat(),traceId=req["trace"],payload=payload)
        GovernanceEvent.model_validate(event)
        db.execute("INSERT INTO evt_outbox(event_id,aggregate_type,aggregate_id,aggregate_version,event_type,payload,"
                   "created_at) VALUES(?,'governance',?,?, 'governance.applied',?,?)",
                   (event["eventId"],item["id"],item["version"]+1,encode(event),utc))
        return dict(impact=impact,auditId=str(aid),difference=difference)


if __name__ == "__main__":
    path = os.getenv("ASP_GOV_FIXTURE_DB")
    try:
        result = run(Database(Path(path)) if path else Database.from_env(), json.load(sys.stdin))
    except (ValueError, KeyError, TypeError, AttributeError):
        result = {"code":40901}
    except Exception:
        result = {"code":50301}
    print(encode(result))
