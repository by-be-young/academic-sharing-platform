"""合成来源回放：不接真实站点，用固定序列覆盖六态、回执与限速。

回放产物是可序列化的回执样本，供下游 ETL 与测试复用（SPEC-COLL-002 §2.2 F 可重放要求）。
"""

from __future__ import annotations

import json
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Iterable

from .ratelimit import DomainRateLimiter
from .state_machine import CollectionTask, ShardReceipt


@dataclass
class SyntheticShard:
    """合成分片：固定输入、失败数与回执状态，可选重复/过期回执。"""

    shard_id: str
    fetched: int
    failed: int
    status: str = "SUCCESS"
    duplicate: bool = False
    stale: bool = False


def load_seed(path: str | Path) -> list[SyntheticShard]:
    raw = json.loads(Path(path).read_text(encoding="utf-8"))
    return [SyntheticShard(**item) for item in raw["shards"]]


def _receipt(task: CollectionTask, shard: SyntheticShard) -> ShardReceipt:
    attempt = task.attempt - 1 if shard.stale else task.attempt
    return ShardReceipt(
        task_id=task.task_id,
        shard_id=shard.shard_id,
        attempt=max(1, attempt),
        status=shard.status,
        fetched=shard.fetched,
        failed=shard.failed,
        checkpoint=f"cursor:{shard.shard_id}",
    )


def replay(
    task: CollectionTask,
    shards: Iterable[SyntheticShard],
    limiter: DomainRateLimiter,
    domain: str = "synthetic.local",
    max_steps: int = 1000,
) -> dict:
    """按分片顺序回放；返回可序列化的回执样本与终态。"""
    limiter.configure(domain, crawl_delay=1.0)
    task.start()
    receipts: list[dict] = []
    steps = 0

    for shard in shards:
        steps += 1
        if steps > max_steps:
            raise RuntimeError("回放步数超限，疑似死循环")
        if shard.stale and task.state.value == "RUNNING":
            # 旧轮次回执：先进入下一轮，验证 attempt 校验能挡住上一轮迟到回执
            task.schedule_retry()
            task.start()
        wait = limiter.acquire(domain)
        if wait > 0:
            # 合成回放不真的等待，直接推进时钟语义：记录等待后继续
            receipts.append({"shardId": shard.shard_id, "decision": f"throttled:{wait:.1f}s"})
        try:
            receipt = _receipt(task, shard)
            decision = task.apply_receipt(receipt)
            receipts.append({"shardId": shard.shard_id, "attempt": receipt.attempt, "decision": decision})
            if shard.duplicate:
                again = task.apply_receipt(receipt)
                receipts.append({"shardId": shard.shard_id, "attempt": receipt.attempt, "decision": again})
        finally:
            limiter.release(domain)

    if task.state.value == "RUNNING":
        task.finish()
    return {
        "taskId": task.task_id,
        "state": task.state.value,
        "resultStatus": task.result_status.value if task.result_status else None,
        "attempt": task.attempt,
        "reopenCount": task.reopen_count,
        "counters": asdict(task.counters),
        "receipts": receipts,
    }
