"""合成来源回放与重复回执幂等的集成测试（对应 AC-2/AC-5/AC-7）。"""

import json
from pathlib import Path

from collector.ratelimit import DomainRateLimiter
from collector.replay import SyntheticShard, load_seed, replay
from collector.state_machine import CollectionTask, ShardReceipt, State


class FakeClock:
    def __init__(self) -> None:
        self.now = 0.0

    def __call__(self) -> float:
        return self.now

    def advance(self, seconds: float) -> None:
        self.now += seconds


SEED = Path(__file__).resolve().parents[2] / "data-plane" / "data" / "synthetic" / "collector_seed.json"


def _limiter() -> DomainRateLimiter:
    return DomainRateLimiter(default_interval=2.0, clock=FakeClock())


def test_seed_file_shape() -> None:
    shards = load_seed(SEED)
    assert [s.shard_id for s in shards] == ["s-001", "s-002", "s-003", "s-004"]
    assert any(s.duplicate for s in shards)
    assert any(s.stale for s in shards)


def test_replay_produces_partial_success() -> None:
    task = CollectionTask("t-replay-1")
    result = replay(task, load_seed(SEED), _limiter())

    assert result["state"] == State.SUCCESS.value
    assert result["resultStatus"] == "partial_success"
    # s-003 是旧轮次回执，被丢弃；其余三个分片计数
    assert result["counters"]["fetched"] == 40 + 35 + 25
    assert result["counters"]["failed"] == 0 + 5 + 25
    decisions = [item["decision"] for item in result["receipts"] if "decision" in item]
    assert "ignored:duplicate" in decisions
    assert "dropped:stale-attempt" in decisions
    json.dumps(result)  # 回执样本可序列化，便于归档重放


def test_duplicate_receipt_does_not_double_count() -> None:
    task = CollectionTask("t-replay-2")
    task.start()
    receipt = ShardReceipt("t-replay-2", "s-1", 1, "SUCCESS", 10, 2)

    assert task.apply_receipt(receipt) == "applied"
    assert task.apply_receipt(receipt) == "ignored:duplicate"
    assert task.counters.fetched == 10
    assert task.counters.failed == 2

    conflict = ShardReceipt("t-replay-2", "s-1", 1, "FAILED", 10, 10)
    assert task.apply_receipt(conflict) == "ignored:conflict"
    assert task.counters.failed == 2


def test_stop_and_reopen_flow() -> None:
    task = CollectionTask("t-replay-3")
    task.start()
    task.request_stop()
    task.confirm_stop()
    assert task.state is State.STOPPED

    # 停止是终态，不能重开；只有 FAILED 可重开
    failed = CollectionTask("t-replay-4")
    failed.start()
    failed.fail()
    failed.reopen()
    assert failed.state is State.PENDING
    assert failed.reopen_count == 1


def test_replay_is_repeatable() -> None:
    shards = load_seed(SEED)
    first = replay(CollectionTask("t-replay-5"), shards, _limiter())
    second = replay(CollectionTask("t-replay-5"), shards, _limiter())

    assert first["counters"] == second["counters"]
    assert first["resultStatus"] == second["resultStatus"]
