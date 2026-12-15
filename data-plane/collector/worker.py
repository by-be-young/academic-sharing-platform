"""采集执行器 MQ  worker（C1-10 最小闭环）：消费 admin 指令，按六态状态机执行并回执。

- collection.task.requested → started → progress → shard.reported → finished/failed；
- collection.task.stop → stop.ack（admin 收到回执才写 STOPPED）；
- 快照落共享目录（ASP_SNAPSHOT_DIR），finished.snapshotPaths 供 ETL 读取；
- 合成记录 is_simulated=True，仅隔离验收链路使用（ASP_ETL_ALLOW_SIMULATED 控制入库）。

运行：PYTHONPATH=data-plane python -m collector.worker
"""

from __future__ import annotations

import datetime as dt
import json
import os
import uuid
from pathlib import Path
from typing import Any

from collector.state_machine import CollectionTask, State
from commons import mq

SNAPSHOT_DIR = Path(os.environ.get("ASP_SNAPSHOT_DIR", ".c110-snapshots"))


def _now_iso() -> str:
    return dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%fZ")


def _event_id() -> str:
    return f"evt_{uuid.uuid4().hex[:16]}"


def _publish(channel, event_type: str, payload: dict[str, Any], trace_id: str) -> None:
    envelope = {
        "eventId": _event_id(),
        "eventType": event_type,
        "occurredAt": _now_iso(),
        "producer": "collector",
        "traceId": trace_id,
        "version": 1,
        "payload": payload,
    }
    mq.publish_envelope(channel, envelope)
    print(f"[collector] published {event_type} task={payload.get('taskId')} event={envelope['eventId']}", flush=True)


def _synthetic_records(task_id: str, source_code: str, count: int) -> list[dict[str, Any]]:
    """合成采集记录（显式 is_simulated），字段覆盖清洗/去重/消歧/检索最小闭环。"""
    records = []
    for i in range(count):
        records.append({
            "external_id": f"c110-{task_id}-{i}",
            "output_type": "paper",
            "title": f"合成成果{task_id}之{i}：知识图谱与学术治理研究",
            "source_url": f"https://example.test/c110/{task_id}/{i}",
            "fetched_at": _now_iso(),
            "year": 2024,
            "doi": f"10.1234/c110.{task_id}.{i}",
            "venue": "合成期刊",
            "abstract": "隔离验收用合成摘要，覆盖检索分词。",
            "keywords": ["知识图谱", "学术治理"],
            "fields": ["0812"],
            "citation_count": 3 * (i + 1),
            "authors": [{
                "name": f"合成作者{i}",
                "author_order": 1,
                "institutions": ["合成大学"],
            }],
            "is_simulated": True,
            "source_record_version": 1,
        })
    return records


class CollectorWorker:
    def __init__(self) -> None:
        self._seen: set[str] = set()
        self._tasks: dict[str, CollectionTask] = {}

    def handle(self, channel, envelope: dict[str, Any]) -> None:
        event_id = str(envelope["eventId"])
        if event_id in self._seen:
            return
        event_type = envelope["eventType"]
        payload = envelope["payload"]
        trace_id = envelope.get("traceId") or f"trace-{uuid.uuid4().hex[:12]}"
        task_id = str(payload["taskId"])
        attempt = int(payload["attempt"])

        if event_type == "collection.task.requested":
            task_version = int(payload["taskVersion"])
            task = CollectionTask(task_id=task_id, attempt=attempt)
            self._tasks[task_id] = task
            task.start()
            _publish(channel, "collection.task.started", {
                "taskId": task_id, "attempt": attempt, "taskVersion": task_version,
                "startedAt": _now_iso(),
            }, trace_id)

            params = payload.get("params") or {}
            if params.get("fail"):
                task.fail()
                _publish(channel, "collection.task.failed", {
                    "taskId": task_id, "attempt": attempt, "taskVersion": task_version,
                    "reasonCode": "synthetic_failure", "retryable": True,
                }, trace_id)
                self._seen.add(event_id)
                return

            count = int(params.get("records", 3))
            records = _synthetic_records(task_id, str(payload.get("sourceCode", "openalex")), count)
            SNAPSHOT_DIR.mkdir(parents=True, exist_ok=True)
            snapshot_path = SNAPSHOT_DIR / f"task_{task_id}_attempt_{attempt}.jsonl"
            snapshot_path.write_text(
                "\n".join(json.dumps(r, ensure_ascii=False) for r in records) + "\n",
                encoding="utf-8",
            )
            _publish(channel, "collection.task.progress", {
                "taskId": task_id, "attempt": attempt, "taskVersion": task_version,
                "fetched": count, "failed": 0, "progressUpdatedAt": _now_iso(),
            }, trace_id)
            _publish(channel, "collection.shard.reported", {
                "taskId": task_id, "attempt": attempt, "shardId": "shard-1",
                "reportedAt": _now_iso(), "status": "SUCCESS",
                "fetched": count, "failed": 0, "checkpoint": str(count),
            }, trace_id)
            task.counters.observe(count, 0)
            task.finish()
            _publish(channel, "collection.task.finished", {
                "taskId": task_id, "attempt": attempt, "taskVersion": task_version,
                "resultStatus": task.result_status.value if task.result_status else None,
                "fetched": count, "failed": 0,
                "snapshotPaths": [str(snapshot_path)],
            }, trace_id)
            self._seen.add(event_id)

        elif event_type == "collection.task.stop":
            _publish(channel, "collection.task.stop.ack", {
                "taskId": task_id, "attempt": attempt,
                "taskVersion": int(payload["taskVersion"]),
                "operationId": str(payload["operationId"]), "stoppedAt": _now_iso(),
            }, trace_id)
            self._seen.add(event_id)


def main() -> None:
    worker = CollectorWorker()
    conn = mq.connect()
    channel = conn.channel()
    mq.declare_topology(channel)

    def handler(envelope: dict[str, Any]) -> None:
        worker.handle(channel, envelope)

    print("[collector] worker consuming collector.commands", flush=True)
    mq.consume("collector.commands", handler, connection=conn)


if __name__ == "__main__":
    main()