"""C1-09 命令版本、停止确认及 RETRYING/FAILED 六态协议验证。"""
import pytest

from collector.admin_adapter import AdminCommandAdapter
from collector.models import State
from collector.replay import Replay
from collector.scheduler.engine import Conflict
from collector.sources import SourceRegistry


def command(source, kind="requested", **updates):
    payload = {"taskId": "admin-task", "attempt": 1, "taskVersion": 1, "sourceId": source.source_id,
               "sourceCode": "synthetic", "sourceConfigVersion": source.config_version,
               "params": {"mode": "full", "windowStart": None, "windowEnd": None}, "requestedBy": "operator"}
    if kind == "stop":
        payload = {"taskId": "admin-task", "attempt": 1, "taskVersion": 3, "operationId": "admin-stop"}
    payload.update(updates)
    return {"eventId": "admin-" + kind, "eventType": "collection.task." + kind,
            "occurredAt": "2026-12-07T00:00:00Z", "producer": "admin-service", "version": 1,
            "traceId": "trace", "payload": payload}


def test_commands_restart_stop_and_late_message(engine, source):
    adapter = AdminCommandAdapter(engine, SourceRegistry(sources=[source]))
    event = command(source)
    assert adapter.accept(event)
    assert not AdminCommandAdapter(engine, adapter.registry).accept(event)
    with pytest.raises(Conflict):
        adapter.accept({**event, "payload": {**event["payload"], "params": {"mode": "incremental"}}})
    with pytest.raises(Conflict):
        adapter.accept({**event, "payload": {**event["payload"], "taskId": "other-task"}})
    with engine.database.transaction() as db:
        assert db.execute("SELECT COUNT(*) FROM executions").fetchone()[0] == 1
    engine.start("admin-task")
    stop = command(source, "stop")
    assert adapter.accept(stop)
    assert engine.get("admin-task").state == State.RUNNING
    engine.acknowledge_stop("admin-task")
    assert engine.events()[-1].payload["operationId"] == "admin-stop"
    assert engine.get("admin-task").state == State.STOPPED
    assert not adapter.accept(stop)


def test_retry_receipts_exhaustion_and_reopen(engine, source, clock, tmp_path):
    adapter = AdminCommandAdapter(engine, SourceRegistry(sources=[source]))
    adapter.accept(command(source))
    engine.start("admin-task")
    delay = engine.fail("admin-task", "page-1", "TEMP", retryable=True)
    assert engine.events()[-1].payload["retryable"] is True
    replay = Replay(tmp_path / "replay.db")
    for event in engine.events():
        replay.apply(event)
    with replay.database.transaction() as db:
        import json
        assert json.loads(db.execute("SELECT body FROM replay_tasks").fetchone()[0])["status"] == "RETRYING"
    clock.advance(delay)
    engine.start("admin-task")
    with engine.edit("admin-task") as (_, task):
        task.retries = engine.settings.max_retries
    engine.fail("admin-task", "page-1", "TEMP", retryable=True)
    assert engine.get("admin-task").state == State.FAILED
    assert engine.events()[-1].payload["retryable"] is False
    reopen = command(source, attempt=2, taskVersion=engine.get("admin-task").version + 1)
    reopen["eventId"] = "admin-reopen"
    assert adapter.accept(reopen)
    assert engine.get("admin-task").state == State.PENDING
    assert engine.get("admin-task").attempt == 2
    engine.start("admin-task")
    assert engine.events()[-1].payload["attempt"] == 2


def test_invalid_source_attempt_and_producer(engine, source):
    adapter = AdminCommandAdapter(engine, SourceRegistry(sources=[source]))
    with pytest.raises(ValueError):
        adapter.accept({**command(source), "producer": "untrusted"})
    with pytest.raises(Conflict):
        adapter.accept(command(source, sourceConfigVersion="obsolete"))
    with engine.database.transaction() as db:
        assert db.execute("SELECT COUNT(*) FROM executions").fetchone()[0] == 0
    adapter.accept(command(source))
    with pytest.raises(Conflict):
        adapter.accept(command(source, attempt=3, taskVersion=10))
