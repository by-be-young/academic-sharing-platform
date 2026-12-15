"""采集任务六态状态机与分片回执（SPEC-COLL-002 §2.2 A/B）。

状态迁移严格按 SPEC 的迁移表执行；非法迁移抛 TransitionError，不静默忽略。
分片回执按契约 `CollectionShardReportedPayload` 的字段接收，先校验 attempt 再计数。
"""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Dict, Set


class State(str, Enum):
    """采集任务六态，顺序与 SPEC-COLL-002 §2.2 A 一致。"""

    PENDING = "PENDING"
    RUNNING = "RUNNING"
    RETRYING = "RETRYING"
    SUCCESS = "SUCCESS"
    FAILED = "FAILED"
    STOPPED = "STOPPED"


class ResultStatus(str, Enum):
    """终态结果，取值与 admin 契约的 resultStatus 一致。"""

    COMPLETE = "complete"
    PARTIAL = "partial_success"


class TransitionError(RuntimeError):
    """非法状态迁移。"""


TERMINAL: Set[State] = {State.SUCCESS, State.FAILED, State.STOPPED}

# 可停止 = 未进入终态；失败终态只能重开（转 PENDING），不算停止。
ALLOWED: Dict[State, Set[State]] = {
    State.PENDING: {State.RUNNING, State.STOPPED},
    State.RUNNING: {State.SUCCESS, State.FAILED, State.RETRYING, State.STOPPED},
    State.RETRYING: {State.RUNNING, State.FAILED, State.STOPPED},
    State.FAILED: {State.RETRYING, State.PENDING},
    State.SUCCESS: set(),
    State.STOPPED: set(),
}


@dataclass
class Counters:
    """采集计数：succeeded 指抓取成功且快照落盘成功，入库不计（SPEC-COLL-002 §2.3）。"""

    fetched: int = 0
    succeeded: int = 0
    failed: int = 0
    skipped: int = 0

    def observe(self, fetched: int, failed: int) -> None:
        if fetched < 0 or failed < 0 or failed > fetched:
            raise ValueError("分片计数非法：需满足 0 <= failed <= fetched")
        self.fetched += fetched
        self.failed += failed
        self.succeeded += fetched - failed

    @property
    def consistent(self) -> bool:
        return self.fetched == self.succeeded + self.failed + self.skipped


@dataclass
class ShardReceipt:
    """契约 CollectionShardReportedPayload 的最小映射。"""

    task_id: str
    shard_id: str
    attempt: int
    status: str
    fetched: int
    failed: int
    checkpoint: str | None = None
    reported_at: str | None = None

    def __post_init__(self) -> None:
        if self.status not in {"SUCCESS", "FAILED", "STOPPED"}:
            raise ValueError(f"非法分片状态: {self.status}")


@dataclass
class CollectionTask:
    """采集任务聚合根：状态、轮次、计数与重开留痕。"""

    task_id: str
    state: State = State.PENDING
    attempt: int = 1
    result_status: ResultStatus | None = None
    counters: Counters = field(default_factory=Counters)
    reopen_count: int = 0
    max_reopen: int = 3
    stop_requested: bool = False
    applied: Dict[tuple[str, int], ShardReceipt] = field(default_factory=dict)

    # --- 状态迁移 ---
    def _to(self, target: State) -> None:
        if target not in ALLOWED[self.state]:
            raise TransitionError(f"{self.state.value} -> {target.value} 不被允许")
        self.state = target

    def start(self) -> None:
        self._to(State.RUNNING)

    def schedule_retry(self) -> None:
        self._to(State.RETRYING)
        self.attempt += 1

    def fail(self) -> None:
        self._to(State.FAILED)

    def request_stop(self) -> None:
        if self.state in TERMINAL:
            raise TransitionError("终态不可停止")
        self.stop_requested = True

    def confirm_stop(self) -> None:
        if self.state in TERMINAL:
            raise TransitionError("终态不可停止")
        self._to(State.STOPPED)

    def finish(self) -> None:
        """按计数判定终态：全成功 -> complete；有成功有失败 -> partial_success；无成功 -> FAILED。"""
        if self.state is not State.RUNNING:
            raise TransitionError("仅 RUNNING 可完成")
        if self.counters.failed == 0:
            self._to(State.SUCCESS)
            self.result_status = ResultStatus.COMPLETE
        elif self.counters.succeeded > 0:
            self._to(State.SUCCESS)
            self.result_status = ResultStatus.PARTIAL
        else:
            self._to(State.FAILED)
            self.result_status = None

    def reopen(self) -> None:
        """失败终态的人工重开；不计为停止，需留痕。"""
        if self.state is not State.FAILED:
            raise TransitionError("仅 FAILED 可重开")
        if self.reopen_count >= self.max_reopen:
            raise TransitionError(f"重开次数已达上限 {self.max_reopen}")
        self._to(State.PENDING)
        self.reopen_count += 1
        self.result_status = None

    # --- 回执 ---
    def apply_receipt(self, receipt: ShardReceipt) -> str:
        """应用分片回执，返回处理结论；重复与过期回执不重复计数。"""
        if receipt.task_id != self.task_id:
            return "rejected:task-mismatch"
        if receipt.attempt < self.attempt:
            return "dropped:stale-attempt"
        if receipt.attempt > self.attempt:
            return "rejected:future-attempt"
        key = (receipt.shard_id, receipt.attempt)
        if key in self.applied:
            same = self.applied[key] == receipt
            return "ignored:duplicate" if same else "ignored:conflict"
        self.applied[key] = receipt
        self.counters.observe(receipt.fetched, receipt.failed)
        if receipt.status == "STOPPED":
            self.stop_requested = True
        return "applied"
