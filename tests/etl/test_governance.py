"""C2-07 真实事务、恢复与差异回滚。"""
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase

from etl.merge import Conflict
from etl.merge.database import Database
from etl.merge.governance import govern


class GovernanceTest(TestCase):
    def setUp(self) -> None:
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.database = Database(Path(directory.name) / "facts.db")
        self.database.initialize_fixture()
        with self.database.transaction() as db:
            db.execute("INSERT INTO out_output(id,output_type,title,version,is_public) VALUES (1,'paper','A',1,1),(2,'paper','B',1,1)")
            db.execute("INSERT INTO sch_scholar(id,display_name,name_norm) VALUES(3,'C','c')")
            db.execute("INSERT INTO out_output_author(id,scholar_id,output_id) VALUES(4,3,1)")
            db.execute("""INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref)
                          VALUES (5,'duplicate','output',1,'ref')""")
        self.req = {"item": {"id": "5", "objectId": "1", "version": 1, "evidence": {"referenceId": "ref"}},
                    "change": {"action": "merge", "targetId": "2", "version": 1}}

    def call(self) -> dict:
        with self.database.transaction() as db:
            return govern(db, self.req)

    def prepare(self) -> None:
        impact = self.call()["impact"]
        self.req.update(expected=impact, key="key", trace="trace", actor="8", preview="preview")
        self.assertEqual([impact[k] for k in ("outputs", "scholars", "search", "ids")], [1, 1, 1, ["1"]])
        self.unchanged()

    def unchanged(self) -> None:
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT version FROM out_output WHERE id=1")["version"], 1)
            for table in ("sys_audit_log", "gov_governance_action", "evt_outbox"):
                self.assertFalse(db.all(f"SELECT * FROM {table}"))

    def test_merge_replay_restore(self) -> None:
        self.prepare()
        result = self.call()
        self.assertEqual(self.call(), result)
        self.req["key"] = "different"
        with self.assertRaises(Conflict):
            self.call()
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT merged_into FROM out_output WHERE id=1")["merged_into"], 2)
            self.assertEqual(db.one("SELECT detail FROM sys_audit_log")["detail"], "difference=0")
            db.execute("""INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref)
                          VALUES (6,'restore','output',1,?)""", (result["auditId"],))
        self.req = {"item": {"id": "6", "objectId": "1", "version": 1,
                             "evidence": {"referenceId": result["auditId"]}}, "change": {"action": "restore", "version": 1}}
        self.req.update(expected=self.call()["impact"], key="restore", trace="restore", actor="8", preview="second")
        self.call()
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT version,deleted,merged_into FROM out_output WHERE id=1"),
                             {"version": 3, "deleted": 0, "merged_into": None})
            self.assertEqual(len(db.all("SELECT * FROM evt_outbox")), 2)

    def test_correction(self) -> None:
        self.req["change"]["action"] = "correct"
        self.req["corrections"] = {"ref": {"outputId": "1", "title": "New title", "approved": True, "version": 1}}
        self.prepare()
        self.call()
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT title FROM out_output WHERE id=1")["title"], "New title")

    def test_correction_rejects_unapproved_or_stale_evidence(self) -> None:
        self.req["change"]["action"] = "correct"
        for evidence in ({"outputId": "1", "title": "T"},
                         {"outputId": "1", "title": "T", "approved": False, "version": 1},
                         {"outputId": "1", "title": "T", "approved": True, "version": 2},
                         {"outputId": "1", "title": "T", "approved": True, "version": "1"}):
            self.req["corrections"] = {"ref": evidence}
            with self.assertRaises(Conflict):
                self.call()
        self.unchanged()

    def test_private_output_has_no_search_impact_or_outbox(self) -> None:
        with self.database.transaction() as db:
            db.execute("INSERT INTO out_output(id,output_type,title,version,is_public) VALUES (7,'paper','P',1,0)")
            db.execute("""INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref)
                          VALUES (8,'duplicate','output',7,'ref2')""")
        self.req = {"item": {"id": "8", "objectId": "7", "version": 1, "evidence": {"referenceId": "ref2"}},
                    "change": {"action": "merge", "targetId": "2", "version": 1}}
        impact = self.call()["impact"]
        self.assertEqual(impact["search"], 0)
        self.req.update(expected=impact, key="private", trace="trace", actor="8", preview="preview")
        self.call()
        with self.database.transaction() as db:
            self.assertFalse(db.all("SELECT * FROM evt_outbox"))
            self.assertEqual(db.one("SELECT affected_search FROM gov_governance_action")["affected_search"], 0)
            self.assertEqual(db.one("SELECT version,deleted,merged_into FROM out_output WHERE id=7"),
                             {"version": 2, "deleted": 1, "merged_into": 2})

    def test_stale_target(self) -> None:
        self.prepare()
        with self.database.transaction() as db:
            db.execute("UPDATE out_output SET version=2 WHERE id=2")
        with self.assertRaises(Conflict):
            self.call()
        self.unchanged()

    def test_post_write_divergence_rolls_back(self) -> None:
        self.prepare()
        with self.database.transaction() as db:
            db.execute("""CREATE TRIGGER drift AFTER UPDATE ON out_output BEGIN
                          UPDATE out_output SET title='diverged' WHERE id=NEW.id; END""")
        with self.assertRaises(Conflict):
            self.call()
        self.unchanged()
