"""C2-07 治理命令隔离 SQLite 事务验收。"""
import json
import sqlite3
from pathlib import Path

import pytest

from etl.merge.database import Database
from etl.merge.governance import run


@pytest.fixture
def db(tmp_path: Path):
    return seed(tmp_path / "governance.sqlite")


def seed(path):
    database = Database(path)
    database.initialize_fixture()
    with database.transaction() as conn:
        conn.execute("ALTER TABLE gov_governance_item ADD COLUMN decided_by INTEGER")
        conn.execute("ALTER TABLE gov_governance_item ADD COLUMN decided_at TEXT")
        conn.execute("ALTER TABLE sys_audit_log ADD COLUMN actor_id INTEGER")
        conn.execute("""CREATE TABLE gov_governance_action (
            id INTEGER PRIMARY KEY, item_id INTEGER, action_code TEXT, idempotency_key TEXT UNIQUE,
            preview_id TEXT, preview_version INTEGER, affected_outputs INTEGER, affected_scholars INTEGER,
            affected_search INTEGER, affected_ids TEXT, before_value TEXT, after_value TEXT, result TEXT,
            audit_id INTEGER, executed_by INTEGER, executed_at TEXT)""")
        conn.execute("INSERT INTO sch_scholar(id,display_name,name_norm) VALUES(7,'合成学者','合成学者')")
        conn.execute("""INSERT INTO out_output(id,output_type,title,title_norm,version,is_public)
            VALUES(10,'paper','旧题名','旧题名',3,1),(11,'paper','主成果','主成果',1,1)""")
        conn.execute("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES(70,10,7,1)")
        conn.execute("""INSERT INTO gov_governance_item(id,kind,status,object_type,object_id,evidence_ref,decision_note,version)
            VALUES(20,'duplicate','pending','output',10,'snapshot-10','{}',2)""")
    return database


def request(action="merge", target="11", *, item="20", version=2, key="exec-1", preview="preview-1"):
    change = {"version": version, "action": action, "reason": "已核实", "targetId": target if action == "merge" else None}
    return {"mode": "inspect", "item": {"id": item, "objectId": "10", "version": version,
            "evidence": {"referenceId": "snapshot-10"}}, "change": change,
            "actor": "9", "trace": "trace-c2-07", "key": key, "previewId": preview}


def test_preview_is_read_only_and_execute_checks_zero_difference(db):
    req = request()
    with db.transaction() as conn:
        before = conn.one("SELECT * FROM out_output WHERE id=10")
    preview = run(db, req)["impact"]
    with db.transaction() as conn:
        after = conn.one("SELECT * FROM out_output WHERE id=10")
    assert before == after
    req.update(mode="apply", expected=preview)
    result = run(db, req)
    assert result["difference"] == 0
    assert result["impact"] == preview
    with db.transaction() as conn:
        assert conn.one("SELECT merged_into,version FROM out_output WHERE id=10") == {"merged_into": 11, "version": 4}
        assert conn.one("SELECT status,version FROM gov_governance_item WHERE id=20") == {"status": "applied", "version": 3}
        assert conn.one("SELECT result FROM gov_governance_action") == {"result": "applied"}
        assert conn.one("SELECT action,detail FROM sys_audit_log") == {"action": "governance.merge", "detail": "difference=0"}
        assert conn.one("SELECT event_type FROM evt_outbox") == {"event_type": "governance.applied"}


def test_same_key_returns_original_and_new_key_is_rejected(db):
    req = request()
    req.update(mode="apply", expected=run(db, req)["impact"])
    first = run(db, req)
    assert run(db, req) == first
    req["key"] = "exec-2"
    with pytest.raises(ValueError):
        run(db, req)


def test_stale_preview_rolls_back_every_write(db):
    req = request()
    req.update(mode="apply", expected={"outputs": 0})
    with pytest.raises(ValueError):
        run(db, req)
    with db.transaction() as conn:
        assert conn.one("SELECT merged_into,version FROM out_output WHERE id=10") == {"merged_into": None, "version": 3}
        assert conn.one("SELECT status FROM gov_governance_item WHERE id=20") == {"status": "pending"}
        assert conn.one("SELECT COUNT(*) AS n FROM sys_audit_log")["n"] == 0
        assert conn.one("SELECT COUNT(*) AS n FROM evt_outbox")["n"] == 0


def test_correct_requires_separately_approved_structured_patch(db):
    req = request("correct", None)
    req["change"]["reason"] = "标题错别字"
    with pytest.raises(ValueError):
        run(db, req)
    with db.transaction() as conn:
        conn.execute("UPDATE gov_governance_item SET decision_note=? WHERE id=20",
                     (json.dumps({"approved": True, "outputId": "10", "version": 3,
                                  "patch": {"title": "更正题名"}}, ensure_ascii=False),))
    result = run(db, req)
    req.update(mode="apply", expected=result["impact"])
    assert run(db, req)["difference"] == 0
    with db.transaction() as conn:
        assert conn.one("SELECT title,title_norm,content_hash,version FROM out_output WHERE id=10") == {
            "title": "更正题名", "title_norm": "更正题名", "content_hash": None, "version": 4}


def test_restore_and_publish(db):
    from etl.merge.outbox import Publisher
    req = request()
    req.update(mode="apply", expected=run(db, req)["impact"])
    run(db, req)
    with db.transaction() as conn:
        action = conn.one("SELECT id FROM gov_governance_action")
        conn.execute("INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref,decision_note,version) "
                     "VALUES(21,'restore','output',10,'snapshot-10',?,2)", (json.dumps({"actionId": action["id"]}),))
    req = request("restore", item="21", key="restore", preview="preview-2")
    req.update(mode="apply", expected=run(db, req)["impact"])
    assert run(db, req)["difference"] == 0
    with db.transaction() as conn:
        assert conn.one("SELECT merged_into,version FROM out_output WHERE id=10") == {"merged_into": None, "version": 5}

    class Sink:
        def publish(self, event):
            return event.payload.affectedOutputIds == ["10"] and event.payload.affectedScholarIds == ["7"]

    assert Publisher(db, Sink()).run_once() == 2


def test_late_failure_rolls_back(db):
    req = request()
    req.update(mode="apply", expected=run(db, req)["impact"])
    with db.transaction() as conn:
        conn.execute("CREATE TRIGGER fail BEFORE INSERT ON evt_outbox BEGIN SELECT RAISE(ABORT, 'fail'); END")
    with pytest.raises(sqlite3.IntegrityError):
        run(db, req)
    with db.transaction() as conn:
        assert conn.one("SELECT version FROM out_output WHERE id=10")["version"] == 3
        assert not conn.one("SELECT * FROM sys_audit_log")
        assert not conn.one("SELECT * FROM gov_governance_action")


if __name__ == "__main__":
    import sys
    path = Path(sys.argv[1])
    if not path.exists():
        seed(path)
    with Database(path).transaction() as conn:
        print(json.dumps(conn.one("SELECT version,merged_into FROM out_output WHERE id=10")))
