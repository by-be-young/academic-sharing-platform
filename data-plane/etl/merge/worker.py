"""ETL 归并 MQ worker（C1-10 最小闭环）：消费 collection.task.finished，真实 MySQL 入库 + Outbox。

- 按 eventId 幂等（evt_consumed，consumer_code='etl-merge'）；
- 从 col_task/col_source 解析任务数据源，构造合规 SourceSpec；
- 读取 finished.snapshotPaths 的 JSONL 快照，走 clean→dedup→disambig→merge 管线；
- 事实与 evt_outbox 同事务提交（writer.merge_batch），发布由 outbox_relay 承担；
- 分片幂等：同 taskId+shardId 重放不重复写事实（etl_shard_idempotency）。

运行：PYTHONPATH=data-plane ASP_ETL_ALLOW_SIMULATED=true python -m etl.merge.worker
"""

from __future__ import annotations

import datetime as dt
import json
import os
from pathlib import Path
from typing import Any

from commons import mq
from commons.config import EtlConfig, load_etl_config
from commons.models import SourceSpec
from commons.mysql_compat import MySqlCompatConnection, connect_mysql
from etl.merge.writer import MergeRepository
from etl.pipeline import run_etl_pipeline

CONSUMER_CODE = "etl-merge"


def _now_mysql() -> str:
    return dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%d %H:%M:%S.%f")


class EtlMergeWorker:
    def __init__(self, conn: MySqlCompatConnection, config: EtlConfig) -> None:
        self.conn = conn
        self.config = config

    def _source_for_task(self, task_id: str) -> SourceSpec:
        row = self.conn.execute(
            "SELECT s.id, s.name, s.robots_allowed, s.license, s.rate_limit "
            "FROM col_task t JOIN col_source s ON s.id = t.source_id WHERE t.id = ?",
            (int(task_id),),
        ).fetchone()
        if row is None:
            raise ValueError(f"任务或数据源不存在: task={task_id}")
        return SourceSpec(
            source_id=int(row["id"]),
            source_code=str(row["name"]),
            source_name=str(row["name"]),
            robots_allowed=bool(row["robots_allowed"]),
            license=row["license"],
            rate_limit=float(row["rate_limit"]) if row["rate_limit"] is not None else None,
        )

    def handle(self, envelope: dict[str, Any]) -> None:
        event_id = str(envelope["eventId"])
        payload = envelope["payload"]
        task_id = str(payload["taskId"])
        attempt = int(payload["attempt"])
        trace_id = str(envelope.get("traceId") or f"trace-c110-{event_id[:12]}")

        dup = self.conn.execute(
            "SELECT 1 FROM evt_consumed WHERE consumer_code = ? AND event_id = ?",
            (CONSUMER_CODE, event_id),
        ).fetchone()
        if dup is not None:
            print(f"[etl-merge] duplicate event ignored: {event_id}", flush=True)
            return

        source = self._source_for_task(task_id)
        records: list[dict[str, Any]] = []
        for path in payload.get("snapshotPaths") or []:
            text = Path(path).read_text(encoding="utf-8")
            records.extend(json.loads(line) for line in text.splitlines() if line.strip())

        repo = MergeRepository(self.conn)
        summary = run_etl_pipeline(
            raw_records=records,
            source=source,
            repo=repo,
            task_id=task_id,
            shard_id="shard-1",
            trace_id=trace_id,
            attempt=attempt,
            config=self.config,
        )
        self.conn.execute(
            "INSERT IGNORE INTO evt_consumed (consumer_code, event_id, aggregate_version, completed_at) "
            "VALUES (?, ?, ?, ?)",
            (CONSUMER_CODE, event_id, int(payload.get("taskVersion", 1)), _now_mysql()),
        )
        self.conn.commit()
        m = summary.merge_result
        print(
            f"[etl-merge] task={task_id} input={summary.total_input} created={m.created_count} "
            f"updated={m.updated_count} unchanged={m.unchanged_count} replay={m.idempotent_replay} "
            f"outbox={len(m.outbox_event_ids)} event={event_id}",
            flush=True,
        )


def main() -> None:
    config = load_etl_config()
    conn = connect_mysql()
    worker = EtlMergeWorker(conn, config)
    print(f"[etl-merge] worker consuming etl.merge.finished (allow_simulated={config.allow_simulated})", flush=True)
    mq.consume("etl.merge.finished", worker.handle)


if __name__ == "__main__":
    main()