"""collector 私有执行投影：原子领取、断点回执、停止确认及失败重开。

不连接 admin 的 col_task。version 是离线投影顺序，接 MQ 时由适配层核对权威版本。
"""
import logging
import random
import sqlite3
import time
from collections.abc import Callable, Iterator
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5

from collector.models import Event, Execution, Shard, ShardReceipt, State
from collector.sources import Source, validate_source
from commons.config import Settings
from commons.storage import Database

TRANSITIONS: dict[State, set[State]] = {
    State.PENDING: {State.RUNNING, State.STOPPED},
    State.RUNNING: {State.SUCCESS, State.FAILED, State.RETRYING, State.STOPPED},
    State.RETRYING: {State.RUNNING, State.FAILED, State.STOPPED},
    State.FAILED: {State.PENDING},
    State.SUCCESS: set(), State.STOPPED: set(),
}


class Conflict(ValueError):
    """拒绝非法迁移、条件版本冲突及同键异载荷。"""


class Engine:
    def __init__(self, settings: Settings, clock: Callable[[], float] = time.time,
                 jitter: Callable[[], float] = random.random):
        self.settings = settings
        self.database = Database(settings.db_path)
        self.clock = clock
        self.jitter = jitter

    def now(self) -> datetime:
        return datetime.fromtimestamp(self.clock(), timezone.utc)

    @contextmanager
    def edit(self, task_id: str) -> Iterator[tuple[sqlite3.Connection, Execution]]:
        rejected: Conflict | None = None
        with self.database.transaction() as db:
            row = db.execute("SELECT body FROM executions WHERE task_id=?", (task_id,)).fetchone()
            if row is None:
                raise KeyError(task_id)
            task = Execution.model_validate_json(row[0])
            original = task.model_copy(deep=True)
            try:
                yield db, task
            except Conflict as error:
                task = original
                task.audit.append({"action": "rejected", "reason": str(error), "at": self.now().isoformat()})
                rejected = error
            db.execute("UPDATE executions SET body=? WHERE task_id=?", (task.model_dump_json(), task_id))
        if rejected:
            raise rejected

    def get(self, task_id: str) -> Execution:
        with self.edit(task_id) as (_, task):
            return task

    def create(self, task_id: str, source: Source, shard_ids: list[str], trace_id: str,
               source_config_version: str) -> Execution:
        result = validate_source(source)
        if not result.eligible:
            raise ValueError(f"40001: {result.reasons}")
        if source_config_version != source.config_version:
            raise Conflict("来源配置版本不一致")
        if not shard_ids or len(set(shard_ids)) != len(shard_ids):
            raise ValueError("分片必须非空且唯一")
        task = Execution(task_id=task_id, source_id=source.source_id,
                         source_config_version=source_config_version, trace_id=trace_id,
                         shards=[Shard(shard_id=s, seq=i) for i, s in enumerate(shard_ids)])
        with self.database.transaction() as db:
            previous = db.execute("SELECT body FROM executions WHERE task_id=?", (task_id,)).fetchone()
            if previous:
                old = Execution.model_validate_json(previous[0])
                if (old.source_id, old.source_config_version, [s.shard_id for s in old.shards], old.trace_id) != (
                    source.source_id, source_config_version, shard_ids, trace_id
                ):
                    raise Conflict("同任务标识异载荷")
                return old
            db.execute("INSERT INTO executions VALUES (?, ?)", (task_id, task.model_dump_json()))
        return task

    def _move(self, task: Execution, target: State) -> None:
        if target not in TRANSITIONS[task.state]:
            raise Conflict(f"非法迁移 {task.state} -> {target}")
        task.audit.append({"action": "transition", "from": task.state.value,
                           "to": target.value, "at": self.now().isoformat()})
        task.state = target
        task.version += 1

    def _emit(self, db: sqlite3.Connection, task: Execution, event_type: str, payload: dict[str, object]) -> Event:
        task.seq += 1
        event = Event(eventId=uuid5(NAMESPACE_URL, f"{task.task_id}/{task.attempt}/{task.seq}/{event_type}").hex,
                      eventType=event_type, occurredAt=self.now(), traceId=task.trace_id, payload=payload)
        db.execute("INSERT INTO receipts VALUES (?, ?)", (event.eventId, event.model_dump_json()))
        if event_type == "collection.task.failed":
            # 只关联标识和失败码，拒绝页正文及材料不得落日志。
            logging.getLogger(__name__).warning("traceId=%s taskId=%s eventId=%s reason=%s",
                                                task.trace_id, task.task_id, event.eventId, payload["reasonCode"])
        return event

    def _base(self, task: Execution) -> dict[str, object]:
        return {"taskId": task.task_id, "attempt": task.attempt, "taskVersion": task.version}

    def start(self, task_id: str) -> None:
        with self.edit(task_id) as (db, task):
            if task.stop_operation:
                raise Conflict("停止在途，不再领取")
            if task.state == State.RETRYING and self.clock() < task.retry_at:
                raise Conflict("尚未到退避时点")
            self._move(task, State.RUNNING)
            if task.started_at is None:
                task.started_at = self.now()
                task.last_progress_at = self.clock()
            self._emit(db, task, "collection.task.started", {**self._base(task), "startedAt": self.now().isoformat()})

    def claim(self, task_id: str) -> Shard | None:
        """事务内领取一个未完成分片；同 taskId+shardId 不重复并发。"""
        with self.edit(task_id) as (_, task):
            if task.state != State.RUNNING or task.stop_operation:
                return None
            if any(s.inflight for s in task.shards):
                return None
            shard = next((s for s in task.shards if s.status != "SUCCESS" and not s.inflight), None)
            if shard:
                shard.inflight = True
                return shard.model_copy(deep=True)
            return None

    def unclaim(self, task_id: str, shard_id: str) -> None:
        with self.edit(task_id) as (_, task):
            next(s for s in task.shards if s.shard_id == shard_id).inflight = False

    def report(self, event: Event, snapshot_path: str | None = None) -> bool:
        """先隔离旧 attempt；重复 event/成功分片无副作用，异内容拒绝。"""
        if event.eventType != "collection.shard.reported":
            raise ValueError("仅接收分片回执")
        receipt = ShardReceipt.model_validate(event.payload)
        with self.edit(receipt.taskId) as (db, task):
            if receipt.attempt < task.attempt:
                task.audit.append({"action": "ignored_old_attempt", "eventId": event.eventId})
                return False
            if receipt.attempt > task.attempt or event.traceId != task.trace_id:
                raise Conflict("未来 attempt 或追踪标识不匹配")
            previous = db.execute("SELECT body FROM receipts WHERE event_id=?", (event.eventId,)).fetchone()
            if previous:
                if Event.model_validate_json(previous[0]) != event:
                    raise Conflict("同 eventId 异载荷")
                return False
            shard = next((s for s in task.shards if s.shard_id == receipt.shardId), None)
            if shard is None:
                raise Conflict("未知分片")
            if shard.status == "SUCCESS":
                if (shard.fetched, shard.failed, shard.checkpoint, receipt.status) != (
                    receipt.fetched, receipt.failed, receipt.checkpoint, "SUCCESS"
                ):
                    raise Conflict("成功分片异内容回执")
                return False
            if task.state != State.RUNNING or not shard.inflight:
                raise Conflict("回执无有效在途分片或乱序")
            if receipt.status == "SUCCESS" and not snapshot_path:
                raise ValueError("快照成功落盘后才可确认分片")
            shard.inflight = False
            shard.status = receipt.status
            shard.fetched, shard.failed = receipt.fetched, receipt.failed
            shard.checkpoint = receipt.checkpoint
            shard.snapshot_path = snapshot_path
            db.execute("INSERT INTO receipts VALUES (?, ?)", (event.eventId, event.model_dump_json()))
            self._progress(db, task)
            return True

    def _progress(self, db: sqlite3.Connection, task: Execution) -> None:
        fraction = sum(s.status == "SUCCESS" for s in task.shards) / len(task.shards)
        if self.clock() - task.last_progress_at >= 30 or fraction - task.last_progress >= 0.1 - 1e-9:
            task.version += 1
            self._emit(db, task, "collection.task.progress", {**self._base(task), "fetched": task.fetched,
                       "failed": task.failed, "progressUpdatedAt": self.now().isoformat()})
            task.last_progress, task.last_progress_at = fraction, self.clock()

    def finish(self, task_id: str) -> None:
        with self.edit(task_id) as (db, task):
            if task.stop_operation or any(s.inflight or s.status != "SUCCESS" for s in task.shards):
                raise Conflict("仍有在途/未完成分片或停止在途")
            self._move(task, State.SUCCESS)
            self._emit(db, task, "collection.task.finished", {**self._base(task),
                       "resultStatus": task.result_status, "fetched": task.fetched, "failed": task.failed,
                       "snapshotPaths": [s.snapshot_path for s in task.shards if s.snapshot_path]})

    def fail(self, task_id: str, shard_id: str, reason: str, *, retryable: bool) -> float:
        """一次失败写日志；默认最多重试三次，重开与自动重试分开。"""
        with self.edit(task_id) as (db, task):
            if task.state not in {State.RUNNING, State.RETRYING}:
                raise Conflict("仅运行/重试态接受执行失败")
            shard = next(s for s in task.shards if s.shard_id == shard_id)
            shard.inflight = False
            shard.failures += 1
            if shard.status != "SUCCESS":
                shard.status = "FAILED"
                shard.failed = 1
                receipt = ShardReceipt(taskId=task_id, attempt=task.attempt, shardId=shard_id,
                                       reportedAt=self.now(), status="FAILED", fetched=shard.fetched,
                                       failed=shard.failed, checkpoint=shard.checkpoint)
                self._emit(db, task, "collection.shard.reported", receipt.model_dump(mode="json"))
            task.audit.append({"action": "failure", "shardId": shard_id, "reason": reason,
                               "at": self.now().isoformat(), "retry": task.retries})
            if task.stop_operation:
                return 0  # 先排空在途，由独立确认操作进入 STOPPED。
            if task.state == State.RUNNING and retryable and task.retries < self.settings.max_retries:
                delay = min(300, 2 * (2 ** min(task.retries, 8)) * (1 + self.jitter()))
                task.retries += 1
                task.retry_at = self.clock() + delay
                self._move(task, State.RETRYING)
                self._emit(db, task, "collection.task.failed", {**self._base(task), "reasonCode": reason,
                           "retryable": True})
                return delay
            self._move(task, State.FAILED)
            self._emit(db, task, "collection.task.failed", {**self._base(task), "reasonCode": reason,
                       "retryable": False})  # 此处已耗尽或不可重试，admin 必须进入 FAILED。
            return 0

    def action(self, task_id: str, action: str, key: str, version: int, actor: str) -> str:
        """离线控制夹具：动作幂等绑定主体/动作/对象/版本，不写 admin 权威任务。"""
        if not key or not actor or action not in {"stop", "reopen"}:
            raise ValueError("动作、幂等键及操作人必填")
        with self.edit(task_id) as (_, task):
            request: dict[str, object] = {"action": action, "version": version, "actor": actor}
            if key in task.actions:
                if task.actions[key] != request:
                    raise Conflict("40902 同键异载荷")
                return uuid5(NAMESPACE_URL, f"{task_id}/{key}").hex
            if task.version != version:
                raise Conflict("40901 条件版本冲突")
            operation_id = uuid5(NAMESPACE_URL, f"{task_id}/{key}").hex
            if action == "stop":
                if task.state not in {State.PENDING, State.RUNNING, State.RETRYING} or task.stop_operation:
                    raise Conflict("40904 非法停止")
                task.stop_operation = operation_id
                task.version += 1
            else:
                if task.state != State.FAILED or any(s.inflight for s in task.shards):
                    raise Conflict("40904 仅排空后的 FAILED 可重开")
                self._move(task, State.PENDING)
                task.attempt += 1
                task.retries, task.retry_at = 0, 0
                task.started_at = None
                for shard in task.shards:
                    if shard.status != "SUCCESS":
                        shard.status = "PENDING"
            task.actions[key] = request
            task.audit.append({**request, "at": self.now().isoformat(), "attempt": task.attempt,
                               "operationId": operation_id})
            return operation_id

    def acknowledge_stop(self, task_id: str) -> None:
        with self.edit(task_id) as (db, task):
            if task.state == State.STOPPED and task.stop_operation:
                return
            if not task.stop_operation or any(s.inflight for s in task.shards):
                raise Conflict("尚无停止请求或在途分片未排空")
            self._move(task, State.STOPPED)
            task.audit.append({"action": "stop_ack", "at": self.now().isoformat(),
                               "processedDestinations": [s.snapshot_path for s in task.shards if s.snapshot_path],
                               "unprocessedShards": [s.shard_id for s in task.shards if s.status != "SUCCESS"]})
            self._emit(db, task, "collection.task.stop.ack", {**self._base(task),
                       "operationId": task.stop_operation, "stoppedAt": self.now().isoformat()})

    def events(self) -> list[Event]:
        with self.database.transaction() as db:
            return [Event.model_validate_json(row[0]) for row in db.execute("SELECT body FROM receipts ORDER BY rowid")]

    def export(self, path: Path) -> None:
        """导出未改变 eventId 的 JSONL，可重复交付。"""
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text("".join(e.model_dump_json() + "\n" for e in self.events()), encoding="utf-8")
