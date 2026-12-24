"""合成来源→共享配额→快照→契约回执→持久化重放的闭环测试。"""
import json
import os
import socket
import subprocess
import sys
from pathlib import Path

import pytest
import yaml
from jsonschema import Draft202012Validator, FormatChecker

from collector.models import Event, State
from collector.replay import Replay
from collector.scheduler.engine import Conflict, Engine
from collector.scheduler.worker import Worker
from collector.sources.synthetic import SyntheticSource

ROOT = Path(__file__).resolve().parents[2]


def worker_for(engine, source):
    return Worker(engine, source, SyntheticSource(ROOT / source.mock_data_ref))


def drain(worker, clock, task_id="task"):
    for _ in range(30):
        if worker.engine.get(task_id).state in {State.SUCCESS, State.FAILED, State.STOPPED}:
            return
        delay = worker.step(task_id)
        clock.advance(max(delay, 0.01))
    pytest.fail("合成任务未在预期步数内终结")


def validate_events(events):
    spec = yaml.safe_load((ROOT / "contracts/events/scholaris.asyncapi.yaml").read_text(encoding="utf-8"))
    for event in events:
        channel = spec["channels"][event.eventType]
        message = next(iter(channel["messages"].values()))["$ref"].split("/")[-1]
        schema = {"$ref": f"#/components/messages/{message}/payload", "components": spec["components"]}
        Draft202012Validator(schema, format_checker=FormatChecker()).validate(event.model_dump(mode="json"))


@pytest.mark.parametrize("fault", ["denied", "schema", "html"])
def test_failed_page_is_traceable(engine, source, task, tmp_path, monkeypatch, fault, caplog):
    """拒绝访问、字段变化和错误页都必须留下可定位的失败回执，且不保存原文。"""
    path = tmp_path / "bad-page.json"
    page = "<html>private@invalid.test</html>" if fault == "html" else {"renamed": [], "checkpoint": None}
    path.write_text(json.dumps({"page-1": page}), encoding="utf-8")
    adapter = SyntheticSource(path)
    if fault == "denied":
        def denied(*args):
            raise PermissionError("private@invalid.test")
        monkeypatch.setattr(adapter, "fetch", denied)
    Worker(engine, source, adapter).step("task")
    result = engine.get("task")
    assert result.state == State.FAILED and result.retries == 0
    assert not any(shard.snapshot_path for shard in result.shards)
    events = engine.events()
    validate_events(events)
    failure = events[-1]
    assert failure.eventType == "collection.task.failed" and failure.traceId == result.trace_id
    assert failure.payload["taskId"] == "task" and not failure.payload["retryable"]
    assert failure.payload["reasonCode"] == ("ACCESS_DENIED" if fault == "denied" else "SYNTHETIC_INVALID_PAGE")
    failed = [entry for entry in result.audit if entry["action"] == "failure"]
    assert [(entry["shardId"], entry["reason"]) for entry in failed] == [("page-1", failure.payload["reasonCode"])]
    assert f"traceId={result.trace_id} taskId=task eventId={failure.eventId}" in caplog.text
    assert "private@invalid.test" not in result.model_dump_json() + failure.model_dump_json() + caplog.text


def test_offline_retry_snapshot_contract_and_replay(engine, source, task, clock, tmp_path, monkeypatch):
    def reject_network(*args, **kwargs):
        raise AssertionError("合成采集不应访问网络")
    monkeypatch.setattr(socket.socket, "connect", reject_network)
    worker = worker_for(engine, source)
    drain(worker, clock)
    execution = engine.get("task")
    assert execution.state == State.SUCCESS and execution.result_status == "partial_success"
    assert execution.retries == 1 and execution.fetched == 2 and execution.failed == 1
    assert all(Path(s.snapshot_path).is_file() for s in execution.shards)
    assert all(json.loads(Path(s.snapshot_path).read_text(encoding="utf-8"))["synthetic"] for s in execution.shards)
    validate_events(engine.events())
    path = tmp_path / "synthetic-receipts.jsonl"
    engine.export(path)
    replay = Replay(tmp_path / "replay.sqlite3")
    first = replay.run(path)
    assert Replay(tmp_path / "replay.sqlite3").run(path) == first
    assert first["task"]["fetched"] == 2 and not first["task"]["downstreamAvailable"]


def test_failed_reopen_reuses_successful_shards_and_rejects_late_receipt(engine, task, source, clock, tmp_path):
    worker = worker_for(engine, source)
    worker.synthetic.pages["page-2"].failures = ["permanent"]
    drain(worker, clock)
    assert engine.get("task").state == State.FAILED
    failed_events = engine.events()
    engine.action("task", "reopen", "reopen", engine.get("task").version, "synthetic-operator")
    drain(worker, clock)
    task = engine.get("task")
    assert task.state == State.SUCCESS and task.attempt == 2 and task.fetched == 2
    successful_page1 = [e for e in engine.events() if e.eventType == "collection.shard.reported"
                        and e.payload["shardId"] == "page-1"]
    assert len(successful_page1) == 1
    replay = Replay(tmp_path / "replay.sqlite3")
    validate_events(engine.events())
    for event in engine.events():
        replay.apply(event)
    late = failed_events[-1].model_copy(update={"eventId": "late-old-attempt"})
    assert not replay.apply(late)


def test_snapshot_failure_never_acknowledges_success(engine, source, task, clock, monkeypatch):
    worker = worker_for(engine, source)
    original = Path.write_text
    def unavailable(path, *args, **kwargs):
        if path.suffix == ".tmp":
            raise OSError("synthetic disk unavailable")
        return original(path, *args, **kwargs)
    monkeypatch.setattr(Path, "write_text", unavailable)
    delay = worker.step("task")
    assert delay > 0
    assert engine.get("task").state == State.RETRYING
    assert not any(e.payload.get("status") == "SUCCESS" for e in engine.events())
    with engine.database.transaction() as db:
        assert db.execute("SELECT COUNT(*) FROM leases").fetchone()[0] == 0


def test_worker_stop_timeout_and_config_version(engine, source, task, clock):
    worker = worker_for(engine, source)
    worker.step("task")
    engine.action("task", "stop", "stop", engine.get("task").version, "operator")
    worker.step("task")
    assert engine.get("task").state == State.STOPPED
    validate_events(engine.events())
    engine.create("timeout", source, ["page-1", "page-2"], "trace", source.config_version)
    engine.start("timeout")
    engine.settings.timeout_seconds = 5
    clock.advance(5)
    worker.step("timeout")
    assert engine.get("timeout").state == State.FAILED
    source.config_version = "changed"
    with pytest.raises(Conflict, match="版本"):
        worker.step("task")


def test_two_tasks_share_request_interval(engine, source, task, clock):
    worker = worker_for(engine, source)
    worker.step("task")
    engine.create("other-task", source, ["page-1"], "trace", source.config_version)
    assert worker.step("other-task") == 10
    assert not engine.get("other-task").shards[0].inflight
    clock.advance(10)
    worker.step("other-task")
    assert engine.get("other-task").state == State.SUCCESS


def test_two_workers_do_not_claim_the_same_shard(engine, task):
    engine.start("task")
    other = Engine(engine.settings, engine.clock)
    assert engine.claim("task").shard_id == "page-1"
    assert other.claim("task") is None


def test_replay_rejects_changed_event_id_content_and_stale_order(engine, source, task, clock, tmp_path):
    drain(worker_for(engine, source), clock)
    replay = Replay(tmp_path / "replay.sqlite3")
    events = engine.events()
    for event in events:
        replay.apply(event)
    changed = events[0].model_copy(update={"traceId": "different"})
    with pytest.raises(Conflict, match="异内容"):
        replay.apply(changed)
    assert not replay.apply(events[0].model_copy(update={"eventId": "out-of-order"}))


def test_cli_installable_demo_and_replay(tmp_path):
    environment = {**os.environ, "ASP_COLLECTOR_DB_PATH": str(tmp_path / "execution.sqlite3"),
                   "ASP_COLLECTOR_SNAPSHOT_DIR": str(tmp_path / "synthetic")}
    output = tmp_path / "synthetic-receipts.jsonl"
    demo = subprocess.run([sys.executable, "-m", "collector", "demo", "--virtual-clock", "--output", str(output)],
                          cwd=ROOT, env=environment, capture_output=True, text=True, timeout=20)
    assert demo.returncode == 0, demo.stderr
    assert json.loads(demo.stdout)["state"] == "SUCCESS"
    replay = subprocess.run([sys.executable, "-m", "collector", "replay", str(output), "--db", str(tmp_path / "replay.db")],
                            cwd=ROOT, env=environment, capture_output=True, text=True, timeout=20)
    assert replay.returncode == 0, replay.stderr
    assert json.loads(replay.stdout)["synthetic-demo"]["fetched"] == 2


def test_committed_samples_match_contract_and_repeat(tmp_path):
    path = ROOT / "data-plane/samples/synthetic-receipts.jsonl"
    events = [Event.model_validate_json(line) for line in path.read_text(encoding="utf-8").splitlines()]
    validate_events(events)
    replay = Replay(tmp_path / "replay.db")
    first = replay.run(path)
    assert replay.run(path) == first
    assert first["synthetic-demo"]["status"] == "SUCCESS"
    for reference in first["synthetic-demo"]["snapshotPaths"]:
        assert (ROOT / reference).is_file()


def test_timeout_while_waiting_for_retry(engine, source, task, clock):
    worker = worker_for(engine, source)
    engine.start("task")
    engine.fail("task", "page-1", "TEMP", retryable=True)
    engine.settings.timeout_seconds = 2
    clock.advance(2)
    worker.step("task")
    assert engine.get("task").state == State.FAILED
    assert engine.events()[-1].payload["reasonCode"] == "TASK_TIMEOUT"


def test_replay_rejects_terminal_reopen_and_version_conflict(engine, source, task, clock, tmp_path):
    drain(worker_for(engine, source), clock)
    replay = Replay(tmp_path / "replay.db")
    events = engine.events()
    assert replay.apply(events[0])
    assert not replay.apply(events[0].model_copy(update={"eventId": "duplicate-started"}))
    changed = events[0].model_copy(update={"eventId": "conflicting-version",
                                         "payload": {**events[0].payload, "startedAt": "2026-12-05T00:00:00Z"}})
    with pytest.raises(Conflict, match="版本异内容"):
        replay.apply(changed)
    for event in events[1:]:
        replay.apply(event)
    future = events[0].model_copy(update={"eventId": "illegal-reopen",
                                        "payload": {**events[0].payload, "attempt": 2}})
    with pytest.raises(Conflict, match="仅失败"):
        replay.apply(future)
