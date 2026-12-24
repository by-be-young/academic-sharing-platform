"""执行一个采集分片，快照成功写入后原子登记回执。"""
import json
import os
from pathlib import Path
from typing import Any, Protocol
from uuid import uuid4

from collector.models import Event, ShardReceipt, State
from collector.scheduler.engine import Conflict, Engine
from collector.scheduler.limiter import DomainLimiter, RateLimited
from collector.sources import Source, validate_source
from collector.sources.errors import FetchFailure


class Fetcher(Protocol):
    """采集数据获取协议：合成目录与真实 HTTP 适配器均实现 fetch。"""

    def fetch(self, shard_id: str, failures: int) -> Any:
        ...


class Worker:
    def __init__(self, engine: Engine, source: Source, fetcher: Fetcher):
        self.engine = engine
        self.source = source
        self.fetcher = fetcher
        # 保留旧属性名，兼容既有合成测试对 worker.synthetic.pages 的访问。
        self.synthetic = fetcher
        self.limiter = DomainLimiter(engine.database, engine.clock)

    def step(self, task_id: str) -> float:
        """返回下次可运行等待秒数；由调用者调度，单步不阻塞睡眠。"""
        engine = self.engine
        task = engine.get(task_id)
        if (task.source_id, task.source_config_version) != (self.source.source_id, self.source.config_version):
            raise Conflict("任务固定来源版本不匹配")
        admission = validate_source(self.source)
        if not admission.eligible:
            raise ValueError(f"40001: {admission.reasons}")
        if task.stop_operation and task.state != State.STOPPED:
            engine.acknowledge_stop(task_id)
            return 0
        if task.state in {State.SUCCESS, State.FAILED, State.STOPPED}:
            return 0
        if task.started_at and engine.clock() - task.started_at.timestamp() >= engine.settings.timeout_seconds:
            unfinished = next((s for s in task.shards if s.status != "SUCCESS"), task.shards[0])
            engine.fail(task_id, unfinished.shard_id, "TASK_TIMEOUT", retryable=False)
            return 0
        if task.state == State.RETRYING and engine.clock() < task.retry_at:
            return task.retry_at - engine.clock()
        if task.state in {State.PENDING, State.RETRYING}:
            engine.start(task_id)
        shard = engine.claim(task_id)
        if shard is None:
            return 0
        try:
            token = self.limiter.acquire(self.source.domain, admission.interval, admission.concurrency)
        except RateLimited as error:
            engine.unclaim(task_id, shard.shard_id)
            return error.retry_after
        try:
            page = self.fetcher.fetch(shard.shard_id, shard.failures)
            page_synthetic = bool(getattr(page, "synthetic", self.source.synthetic))
            if page_synthetic != self.source.synthetic:
                raise FetchFailure("PAGE_SYNTHETIC_FLAG_MISMATCH", retryable=False)
            records = [record.model_dump() if hasattr(record, "model_dump") else dict(record)
                       for record in page.records]
            directory = engine.settings.snapshot_dir / task_id
            directory.mkdir(parents=True, exist_ok=True)
            prefix = "synthetic" if page_synthetic else "real"
            path = directory / f"{prefix}-{shard.shard_id}.json"
            temporary = path.with_suffix(f".{uuid4().hex}.tmp")
            try:
                temporary.write_text(json.dumps({"synthetic": page_synthetic, "records": records},
                                                ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
                os.replace(temporary, path)
            finally:
                temporary.unlink(missing_ok=True)
            if not page_synthetic:
                # 真实来源快照独立标记，便于下游按 synthetic=false 严格区分。
                payload = json.loads(path.read_text(encoding="utf-8"))
                if payload.get("synthetic") is not False:
                    raise FetchFailure("REAL_SNAPSHOT_MARKER_MISSING", retryable=False)
            receipt = ShardReceipt(taskId=task_id, attempt=task.attempt, shardId=shard.shard_id,
                                   reportedAt=engine.now(), status="SUCCESS", fetched=len(page.records),
                                   failed=page.failed, checkpoint=page.checkpoint)
            engine.report(Event(eventId=uuid4().hex, eventType="collection.shard.reported", occurredAt=engine.now(),
                                traceId=task.trace_id, payload=receipt.model_dump(mode="json")), path.as_posix())
        except PermissionError:
            return engine.fail(task_id, shard.shard_id, "ACCESS_DENIED", retryable=False)
        except FetchFailure as error:
            return engine.fail(task_id, shard.shard_id, str(error), retryable=error.retryable)
        except OSError:
            return engine.fail(task_id, shard.shard_id, "SNAPSHOT_WRITE_FAILED", retryable=True)
        finally:
            self.limiter.release(token)
        current = engine.get(task_id)
        if current.stop_operation:
            engine.acknowledge_stop(task_id)
        elif all(s.status == "SUCCESS" for s in current.shards):
            engine.finish(task_id)
        return 0
