"""事件契约、发布失败和确认前崩溃重投；派生夹具持久幂等。"""
import json
import sqlite3
from pathlib import Path

import pytest
import yaml
from jsonschema import Draft202012Validator, FormatChecker

from etl.events import OutputEvent
from etl.merge import Merger
from etl.merge.outbox import Publisher
from etl.models import Receipt


def ingest(database,records):
    return Merger(database,formal=False).apply(records,Receipt(event_id="input",task_id="task",shard_id="page",trace_id="trace"))


class Projection:
    """消费者仅保存自有版本视图；不提供真实索引服务或跨域回源。"""
    def __init__(self,path):
        self.path=path
        with sqlite3.connect(path) as db:
            db.executescript("CREATE TABLE IF NOT EXISTS seen (event_id TEXT PRIMARY KEY, content TEXT); CREATE TABLE IF NOT EXISTS projection (id TEXT PRIMARY KEY,version INTEGER,change TEXT)")

    def publish(self,event):
        with sqlite3.connect(self.path) as db:
            prior=db.execute("SELECT content FROM seen WHERE event_id=?",(event.eventId,)).fetchone()
            if prior:
                assert prior[0]==event.model_dump_json()
                return True
            p=event.payload
            old=db.execute("SELECT version FROM projection WHERE id=?",(p.outputId,)).fetchone()
            if old is None or p.outputVersion > old[0]:
                db.execute("INSERT INTO projection VALUES (?,?,?) ON CONFLICT(id) DO UPDATE SET version=excluded.version,change=excluded.change",(p.outputId,p.outputVersion,p.change))
            db.execute("INSERT INTO seen VALUES (?,?)",(event.eventId,event.model_dump_json()))
        return True


def test_actual_events_match_frozen_contract(etl_database,etl_records):
    ingest(etl_database,etl_records)
    spec=yaml.safe_load((Path(__file__).parents[2]/"contracts/events/scholaris.asyncapi.yaml").read_text(encoding="utf-8"))
    schema={"$ref":"#/components/messages/OutputIngested/payload","components":spec["components"]}
    validator=Draft202012Validator(schema,format_checker=FormatChecker())
    with etl_database.transaction() as db:
        events=db.all("SELECT payload FROM evt_outbox")
    for row in events:
        data=json.loads(row["payload"])
        validator.validate(data)
        OutputEvent.model_validate(data)


def test_publish_failure_retains_fact_and_pending(etl_database,etl_records,tmp_path):
    ingest(etl_database,etl_records)
    class Reject:
        def publish(self,event):
            return False
    with pytest.raises(ConnectionError):
        Publisher(etl_database,Reject()).run_once()
    with etl_database.transaction() as db:
        assert db.one("SELECT COUNT(*) n FROM out_output")["n"]==4
        assert db.one("SELECT COUNT(*) n FROM evt_outbox WHERE published_at IS NULL")["n"]==4
    assert Publisher(etl_database,Projection(tmp_path/"projection.db")).run_once()==4
    assert Publisher(etl_database,Projection(tmp_path/"projection.db")).run_once()==0


def test_crash_after_send_restarts_same_event(etl_database,etl_records,tmp_path):
    ingest(etl_database,etl_records)
    projection=Projection(tmp_path/"projection.db")
    def crash():
        raise OSError("after confirm, before mark")
    with pytest.raises(OSError):
        Publisher(etl_database,projection,checkpoint=crash).run_once()
    assert Publisher(etl_database,Projection(projection.path)).run_once()==4
    with sqlite3.connect(projection.path) as db:
        assert db.execute("SELECT COUNT(*) FROM seen").fetchone()[0]==4
        assert db.execute("SELECT COUNT(*) FROM projection").fetchone()[0]==4


def test_duplicate_and_old_object_version(etl_database,etl_records,tmp_path):
    ingest(etl_database,etl_records[:1])
    with etl_database.transaction() as db:
        event=OutputEvent.model_validate_json(db.one("SELECT payload FROM evt_outbox")["payload"])
    projection=Projection(tmp_path/"projection.db")
    new=event.model_copy(deep=True)
    new.eventId="v2"
    new.payload.outputVersion=2
    new.payload.change="removed"
    projection.publish(new)
    projection.publish(event)
    projection.publish(new)
    with sqlite3.connect(projection.path) as db:
        assert db.execute("SELECT version,change FROM projection").fetchone()==(2,"removed")
        assert db.execute("SELECT COUNT(*) FROM seen").fetchone()[0]==2
