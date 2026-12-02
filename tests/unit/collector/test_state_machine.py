"""六态状态机与终态映射的单元测试（对应 SPEC-COLL-002 §2.2 A、AC-1/AC-7）。"""

import pytest

from collector.state_machine import (
    CollectionTask,
    ResultStatus,
    ShardReceipt,
    State,
    TransitionError,
)


def _success(task: CollectionTask, shard: str = "s-1", fetched: int = 10, failed: int = 0) -> str:
    receipt = ShardReceipt(
        task_id=task.task_id,
        shard_id=shard,
        attempt=task.attempt,
        status="SUCCESS",
        fetched=fetched,
        failed=failed,
    )
    return task.apply_receipt(receipt)


def test_six_states_main_path() -> None:
    task = CollectionTask("t-1")
    assert task.state is State.PENDING

    task.start()
    assert task.state is State.RUNNING

    _success(task)
    task.finish()
    assert task.state is State.SUCCESS
    assert task.result_status is ResultStatus.COMPLETE


def test_partial_success_maps_to_success_terminal() -> None:
    task = CollectionTask("t-2")
    task.start()
    _success(task, "s-1", fetched=10, failed=0)
    _success(task, "s-2", fetched=10, failed=4)
    task.finish()

    assert task.state is State.SUCCESS
    assert task.result_status is ResultStatus.PARTIAL
    assert task.counters.succeeded == 16
    assert task.counters.failed == 4
    assert task.counters.consistent


def test_all_failed_goes_failed() -> None:
    task = CollectionTask("t-3")
    task.start()
    _success(task, "s-1", fetched=5, failed=5)
    task.finish()

    assert task.state is State.FAILED
    assert task.result_status is None


def test_retry_increments_attempt_and_old_receipt_is_dropped() -> None:
    task = CollectionTask("t-4")
    task.start()
    task.schedule_retry()
    assert task.attempt == 2

    stale = ShardReceipt("t-4", "s-1", 1, "SUCCESS", 10, 0)
    assert task.apply_receipt(stale) == "dropped:stale-attempt"
    assert task.counters.fetched == 0


def test_stop_only_before_terminal() -> None:
    task = CollectionTask("t-5")
    task.start()
    task.request_stop()
    task.confirm_stop()
    assert task.state is State.STOPPED

    with pytest.raises(TransitionError):
        task.request_stop()
    with pytest.raises(TransitionError):
        task.confirm_stop()


def test_success_terminal_cannot_stop() -> None:
    task = CollectionTask("t-6")
    task.start()
    task.finish()

    with pytest.raises(TransitionError):
        task.request_stop()


def test_illegal_transition_raises() -> None:
    task = CollectionTask("t-7")
    with pytest.raises(TransitionError):
        task.finish()  # PENDING 不能直接完成

    task.start()
    task.finish()
    with pytest.raises(TransitionError):
        task.start()  # SUCCESS 是终态


def test_reopen_from_failed_and_limit() -> None:
    task = CollectionTask("t-8")
    task.start()
    task.fail()
    task.reopen()
    assert task.state is State.PENDING
    assert task.reopen_count == 1

    for _ in range(2):
        task.start()
        task.fail()
        task.reopen()
    assert task.reopen_count == 3

    task.start()
    task.fail()
    with pytest.raises(TransitionError):
        task.reopen()


def test_stopped_cannot_reopen() -> None:
    task = CollectionTask("t-9")
    task.start()
    task.confirm_stop()
    with pytest.raises(TransitionError):
        task.reopen()
