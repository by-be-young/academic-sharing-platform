"""冻结六态迁移矩阵、自动重试和动作幂等边界。"""
from datetime import datetime, timezone

import pytest

from collector.models import Event, Execution, Shard, ShardReceipt, State
from collector.scheduler.engine import Conflict, Engine

ALLOWED = {
    ("PENDING", "RUNNING"), ("PENDING", "STOPPED"),
    ("RUNNING", "SUCCESS"), ("RUNNING", "FAILED"), ("RUNNING", "RETRYING"), ("RUNNING", "STOPPED"),
    ("RETRYING", "RUNNING"), ("RETRYING", "FAILED"), ("RETRYING", "STOPPED"), ("FAILED", "PENDING"),
}


@pytest.mark.parametrize("before", list(State))
@pytest.mark.parametrize("after", list(State))
def test_all_six_state_edges(engine, before, after):
    execution = Execution(task_id="matrix", source_id="synthetic-paper", source_config_version="v1",
                          trace_id="trace", shards=[Shard(shard_id="one", seq=0)], state=before)
    if (before, after) in ALLOWED:
        engine._move(execution, after)
        assert execution.state == after and execution.version == 2
    else:
        with pytest.raises(Conflict):
            engine._move(execution, after)
        assert execution.state == before and execution.version == 1


def report(engine, *, shard_id="page-1", event_id="event", attempt=1, fetched=1, failed=0):
    payload = ShardReceipt(taskId="task", attempt=attempt, shardId=shard_id, reportedAt=engine.now(),
                           status="SUCCESS", fetched=fetched, failed=failed, checkpoint="cursor:page-2")
    event = Event(eventId=event_id, eventType="collection.shard.reported", occurredAt=engine.now(), traceId="trace",
                  payload=payload.model_dump(mode="json"))
    return event


def test_start_claim_and_duplicate_receipts(engine, task):
    engine.start("task")
    assert engine.claim("task").shard_id == "page-1"
    assert engine.claim("task") is None
    event = report(engine)
    assert engine.report(event, "synthetic-one.json")
    count = len(engine.events())
    assert not engine.report(event, "synthetic-one.json")
    assert not engine.report(event.model_copy(update={"eventId": "new-delivery"}), "synthetic-one.json")
    assert len(engine.events()) == count
    assert engine.get("task").fetched == 1
    with pytest.raises(Conflict, match="异载荷"):
        engine.report(event.model_copy(update={"payload": {**event.payload, "fetched": 5}}), "synthetic-one.json")
    with pytest.raises(Conflict, match="异内容"):
        engine.report(report(engine, event_id="conflict", fetched=6), "synthetic-one.json")


def test_checkpoint_survives_new_engine_and_partial_result(engine, task):
    engine.start("task")
    engine.claim("task")
    engine.report(report(engine), "synthetic-one.json")
    resumed = Engine(engine.settings, engine.clock)
    assert resumed.get("task").shards[0].checkpoint == "cursor:page-2"
    assert resumed.claim("task").shard_id == "page-2"
    resumed.report(report(resumed, shard_id="page-2", event_id="second", failed=1), "synthetic-two.json")
    resumed.finish("task")
    assert resumed.get("task").result_status == "partial_success"
    finished = resumed.events()[-1]
    assert finished.payload["snapshotPaths"] == ["synthetic-one.json", "synthetic-two.json"]
    with pytest.raises(Conflict):
        resumed.action("task", "stop", "stop", resumed.get("task").version, "operator")


@pytest.mark.parametrize("state", [State.PENDING, State.RUNNING, State.RETRYING])
def test_stop_only_worker_confirmation(engine, task, state):
    if state != State.PENDING:
        engine.start("task")
    if state == State.RETRYING:
        engine.fail("task", "page-1", "TEMP", retryable=True)
    version = engine.get("task").version
    operation = engine.action("task", "stop", "key", version, "operator")
    assert engine.get("task").state == state
    assert engine.action("task", "stop", "key", version, "operator") == operation
    with pytest.raises(Conflict, match="40902"):
        engine.action("task", "stop", "key", version, "different-operator")
    assert engine.claim("task") is None
    engine.acknowledge_stop("task")
    engine.acknowledge_stop("task")
    assert engine.get("task").state == State.STOPPED
    assert engine.get("task").audit[-1]["unprocessedShards"] == ["page-1", "page-2"]
    assert engine.events()[-1].payload["operationId"] == operation
    with pytest.raises(Conflict):
        engine.action("task", "reopen", "new-key", engine.get("task").version, "operator")


def test_inflight_stop_drains_and_preserves_destination(engine, task):
    engine.start("task")
    engine.claim("task")
    engine.action("task", "stop", "stop", engine.get("task").version, "operator")
    with pytest.raises(Conflict):
        engine.acknowledge_stop("task")
    with pytest.raises(Conflict):
        engine.finish("task")
    engine.report(report(engine), "synthetic-one.json")
    engine.acknowledge_stop("task")
    audit = engine.get("task").audit[-1]
    assert audit["processedDestinations"] == ["synthetic-one.json"]
    assert audit["unprocessedShards"] == ["page-2"]


def test_three_retries_then_failed_and_reopen_isolated(engine, task, clock):
    engine.start("task")
    engine.claim("task")
    engine.report(report(engine), "synthetic-one.json")
    for expected_delay in [3, 6, 12]:
        engine.claim("task")
        assert engine.fail("task", "page-2", "TEMP", retryable=True) == expected_delay
        assert engine.get("task").state == State.RETRYING
        with pytest.raises(Conflict, match="退避"):
            engine.start("task")
        clock.advance(expected_delay)
        engine.start("task")
    engine.claim("task")
    engine.fail("task", "page-2", "TEMP", retryable=True)
    assert engine.get("task").state == State.FAILED
    assert engine.get("task").retries == 3
    version = engine.get("task").version
    with pytest.raises(Conflict):
        engine.action("task", "stop", "no-stop", version, "operator")
    engine.action("task", "reopen", "reopen", version, "operator")
    engine.action("task", "reopen", "reopen", version, "operator")
    assert engine.get("task").attempt == 2
    assert not engine.report(report(engine, shard_id="page-2", event_id="late-old"), "synthetic-two.json")
    engine.start("task")
    assert engine.claim("task").shard_id == "page-2"
    engine.report(report(engine, shard_id="page-2", event_id="current", attempt=2), "synthetic-two.json")
    engine.finish("task")
    assert engine.get("task").fetched == 2


def test_version_conflict_and_unclaimed_receipt(engine, task):
    with pytest.raises(Conflict, match="40901"):
        engine.action("task", "stop", "key", 999, "operator")
    with pytest.raises(ValueError):
        engine.action("task", "stop", "", 1, "operator")
    engine.start("task")
    with pytest.raises(Conflict, match="乱序"):
        engine.report(report(engine), "synthetic-one.json")
    engine.claim("task")
    with pytest.raises(ValueError, match="快照"):
        engine.report(report(engine))
    assert engine.get("task").shards[0].inflight  # 无效回执回滚事务。


def test_config_retry_zero_and_cap(engine, task, clock):
    engine.settings.max_retries = 0
    engine.start("task")
    engine.fail("task", "page-1", "TEMP", retryable=True)
    assert engine.get("task").state == State.FAILED
    engine.settings.max_retries = 20
    engine.action("task", "reopen", "reopen", engine.get("task").version, "operator")
    engine.start("task")
    with engine.edit("task") as (_, mutable):
        mutable.retries = 15
    assert engine.fail("task", "page-1", "TEMP", retryable=True) == 300


def test_progress_30_seconds_or_ten_percent(engine, source, clock):
    engine.create("task", source, [f"s{i}" for i in range(20)], "trace", source.config_version)
    engine.start("task")
    for i in range(3):
        engine.claim("task")
        if i == 2:
            clock.advance(30)
        engine.report(report(engine, shard_id=f"s{i}", event_id=f"e{i}"), f"synthetic-{i}.json")
        progress = [e for e in engine.events() if e.eventType == "collection.task.progress"]
        assert len(progress) == [0, 1, 2][i]


def test_utc_and_extra_fields_rejected():
    from pydantic import ValidationError
    with pytest.raises(ValidationError):
        ShardReceipt(taskId="t", attempt=1, shardId="s", status="SUCCESS", fetched=1, failed=0,
                     checkpoint=None, reportedAt=datetime(2026, 12, 4))
    with pytest.raises(ValidationError):
        Event(eventId="e", eventType="x", occurredAt=datetime.now(timezone.utc), traceId="t", payload={}, seq=1)


def test_future_attempt_wrong_trace_and_unknown_shard_rejected(engine, task):
    engine.start("task")
    engine.claim("task")
    for event in [report(engine, attempt=2), report(engine).model_copy(update={"traceId": "wrong"}),
                  report(engine, shard_id="unknown")]:
        with pytest.raises(Conflict):
            engine.report(event, "synthetic-one.json")
        assert engine.get("task").audit[-1]["action"] == "rejected"
    assert engine.get("task").shards[0].inflight


def test_task_idempotency_and_invalid_shards(engine, source, task):
    assert engine.create("task", source, ["page-1", "page-2"], "trace", source.config_version) == task
    with pytest.raises(Conflict):
        engine.create("task", source, ["different"], "trace", source.config_version)
    for shards in [[], ["same", "same"]]:
        with pytest.raises(ValueError):
            engine.create("new", source, shards, "trace", source.config_version)


def test_stop_during_failed_inflight_confirms_without_retry(engine, task):
    engine.start("task")
    engine.claim("task")
    engine.action("task", "stop", "key", engine.get("task").version, "operator")
    assert engine.fail("task", "page-1", "TEMP", retryable=True) == 0
    assert engine.get("task").state == State.RUNNING
    engine.acknowledge_stop("task")
    assert engine.get("task").state == State.STOPPED
