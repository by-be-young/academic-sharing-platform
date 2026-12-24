"""C2-07 真实事务、恢复与差异回滚（统一采用 mode=inspect/apply 协议）。"""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase

from etl.merge.database import Database
from etl.merge.governance import run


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
            db.execute("""INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref,decision_note,version)
                          VALUES (5,'duplicate','output',1,'ref','{}',1)""")
        self.req = {"item": {"id": "5", "objectId": "1", "version": 1, "evidence": {"referenceId": "ref"}},
                    "change": {"action": "merge", "targetId": "2", "version": 1}}

    def preview(self) -> dict:
        return run(self.database, {"mode": "inspect", **self.req})["impact"]

    def apply(self, expected: dict, *, key: str = "key", preview: str = "preview") -> dict:
        return run(self.database, {"mode": "apply", **self.req, "expected": expected, "key": key,
                                   "trace": "trace", "actor": "8", "previewId": preview})

    def prepare(self) -> dict:
        impact = self.preview()
        self.assertEqual([impact[k] for k in ("outputs", "scholars", "search", "ids")],
                         [1, 1, 1, ["1", "3"]])
        self.unchanged()
        return impact

    def unchanged(self) -> None:
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT version FROM out_output WHERE id=1")["version"], 1)
            for table in ("sys_audit_log", "gov_governance_action", "evt_outbox"):
                self.assertFalse(db.all(f"SELECT * FROM {table}"))

    def test_merge_replay_restore(self) -> None:
        impact = self.prepare()
        result = self.apply(impact)
        self.assertEqual(self.apply(impact), result)
        with self.assertRaises(ValueError):
            self.apply(impact, key="different")
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT merged_into,deleted FROM out_output WHERE id=1"),
                             {"merged_into": 2, "deleted": 1})
            self.assertEqual(db.one("SELECT detail FROM sys_audit_log")["detail"], "difference=0")
            self.assertEqual(db.one("SELECT event_type FROM evt_outbox")["event_type"], "governance.applied")
            db.execute("""INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref,decision_note,version)
                          VALUES (6,'restore','output',1,?,?,1)""",
                       (result["auditId"], json.dumps({"actionId": db.one(
                           "SELECT id FROM gov_governance_action")["id"]})))
        self.req = {"item": {"id": "6", "objectId": "1", "version": 1,
                             "evidence": {"referenceId": result["auditId"]}},
                    "change": {"action": "restore", "version": 1}}
        restore_impact = self.preview()
        self.apply(restore_impact, key="restore", preview="second")
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT version,deleted,merged_into FROM out_output WHERE id=1"),
                             {"version": 3, "deleted": 0, "merged_into": None})
            self.assertEqual(len(db.all("SELECT * FROM evt_outbox")), 2)

    def test_correction(self) -> None:
        with self.database.transaction() as db:
            db.execute("UPDATE gov_governance_item SET decision_note=? WHERE id=5",
                       (json.dumps({"approved": True, "outputId": "1", "version": 1,
                                    "patch": {"title": "New title"}}),))
        self.req["change"]["action"] = "correct"
        impact = self.preview()
        self.apply(impact)
        with self.database.transaction() as db:
            self.assertEqual(db.one("SELECT title FROM out_output WHERE id=1")["title"], "New title")

    def test_correction_rejects_unapproved_or_stale_evidence(self) -> None:
        self.req["change"]["action"] = "correct"
        for note in ({},
                     {"approved": False, "outputId": "1", "version": 1, "patch": {"title": "T"}},
                     {"approved": True, "outputId": "1", "version": 2, "patch": {"title": "T"}},
                     {"approved": True, "outputId": "1", "version": True, "patch": {"title": "T"}}):
            with self.database.transaction() as db:
                db.execute("UPDATE gov_governance_item SET decision_note=? WHERE id=5", (json.dumps(note),))
            with self.assertRaises(ValueError):
                self.preview()
        self.unchanged()

    def test_private_output_has_no_search_impact_or_outbox(self) -> None:
        with self.database.transaction() as db:
            db.execute("INSERT INTO out_output(id,output_type,title,version,is_public) VALUES (7,'paper','P',1,0)")
            db.execute("""INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref,decision_note,version)
                          VALUES (8,'duplicate','output',7,'ref2','{}',1)""")
        self.req = {"item": {"id": "8", "objectId": "7", "version": 1, "evidence": {"referenceId": "ref2"}},
                    "change": {"action": "merge", "targetId": "2", "version": 1}}
        impact = self.preview()
        self.assertEqual(impact["search"], 0)
        self.apply(impact, key="private")
        with self.database.transaction() as db:
            self.assertFalse(db.all("SELECT * FROM evt_outbox"))
            self.assertEqual(db.one("SELECT affected_search FROM gov_governance_action")["affected_search"], 0)
            self.assertEqual(db.one("SELECT version,deleted,merged_into FROM out_output WHERE id=7"),
                             {"version": 2, "deleted": 1, "merged_into": 2})

    def test_stale_target(self) -> None:
        impact = self.prepare()
        with self.database.transaction() as db:
            db.execute("UPDATE out_output SET version=2 WHERE id=2")
        with self.assertRaises(ValueError):
            self.apply(impact)
        self.unchanged()

    def test_post_write_divergence_rolls_back(self) -> None:
        impact = self.prepare()
        with self.database.transaction() as db:
            db.execute("""CREATE TRIGGER drift AFTER UPDATE ON out_output BEGIN
                          UPDATE out_output SET title='diverged' WHERE id=NEW.id; END""")
        with self.assertRaises(ValueError):
            self.apply(impact)
        self.unchanged()