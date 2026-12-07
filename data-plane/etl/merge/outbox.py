"""Outbox 事件发布器与消费端幂等/版本守卫（SPEC-ETL-003 R5/R6、AsyncAPI x-delivery-policy）。"""

from __future__ import annotations

import datetime as dt
import json
import sqlite3
from dataclasses import dataclass, field
from typing import Any, Callable

from commons.config import EtlConfig


@dataclass
class OutboxPublishResult:
    """Outbox 单轮投递统计。"""

    published: list[dict[str, Any]] = field(default_factory=list)
    dead_lettered: list[dict[str, Any]] = field(default_factory=list)
    attempts: int = 0


class OutboxPublisher:
    """从 evt_outbox 读取未投递事件，支持失败重试与重放（SPEC-ETL-003 R6 / P3）。"""

    def __init__(self, conn: sqlite3.Connection, config: EtlConfig | None = None) -> None:
        self.conn = conn
        self.config = config or EtlConfig()

    def pending_events(self) -> list[dict[str, Any]]:
        rows = self.conn.execute(
            "SELECT event_id, payload FROM evt_outbox WHERE published_at IS NULL ORDER BY created_at, event_id"
        ).fetchall()
        return [json.loads(r["payload"]) for r in rows]

    def publish_pending(
        self,
        sink: Callable[[dict[str, Any]], None],
    ) -> OutboxPublishResult:
        rows = self.conn.execute(
            "SELECT event_id, payload FROM evt_outbox WHERE published_at IS NULL ORDER BY created_at, event_id"
        ).fetchall()
        res = OutboxPublishResult()
        for row in rows:
            event_id = str(row["event_id"])
            envelope = json.loads(row["payload"])
            delivered = False
            last_error = ""
            for _ in range(self.config.retry_max):
                res.attempts += 1
                try:
                    sink(envelope)
                    delivered = True
                    break
                except Exception as exc:
                    last_error = str(exc)

            if delivered:
                now_iso = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%fZ")
                self.conn.execute(
                    "UPDATE evt_outbox SET published_at = ? WHERE event_id = ?",
                    (now_iso, event_id),
                )
                self.conn.commit()
                res.published.append(envelope)
            else:
                res.dead_lettered.append({"eventId": event_id, "error": last_error, "envelope": envelope})
        return res


@dataclass(frozen=True)
class ConsumeDecision:
    """消费端幂等与版本防乱序处理结论。"""

    accepted: bool
    reason: str
    event_id: str
    aggregate_id: str
    aggregate_version: int


class EventConsumerIdempotencyGuard:
    """消费端 eventId 幂等与版本守卫（SPEC-ETL-003 R5/R6、AsyncAPI 契约）。"""

    def __init__(self, conn: sqlite3.Connection, consumer_code: str = "search-indexer") -> None:
        self.conn = conn
        self.consumer_code = consumer_code

    def process(
        self,
        envelope: dict[str, Any],
        handler: Callable[[dict[str, Any]], None] | None = None,
    ) -> ConsumeDecision:
        event_id = str(envelope["eventId"])
        payload = envelope["payload"]
        agg_id = str(payload["outputId"])
        agg_ver = int(payload["outputVersion"])

        # 1. 按 (consumer_code, event_id) 幂等去重
        dup = self.conn.execute(
            "SELECT 1 FROM evt_consumed WHERE consumer_code = ? AND event_id = ?",
            (self.consumer_code, event_id),
        ).fetchone()
        if dup is not None:
            return ConsumeDecision(
                accepted=False,
                reason="ignored:duplicate_event_id",
                event_id=event_id,
                aggregate_id=agg_id,
                aggregate_version=agg_ver,
            )

        # 2. 按对象版本防止乱序旧覆盖（incoming <= current 则丢弃）
        latest = self.conn.execute(
            """
            SELECT MAX(consumed.aggregate_version) AS max_ver
            FROM evt_consumed AS consumed
            JOIN evt_outbox AS outbox ON outbox.event_id = consumed.event_id
            WHERE consumed.consumer_code = ? AND outbox.aggregate_id = ?
            """,
            (self.consumer_code, agg_id),
        ).fetchone()
        if latest is not None and latest["max_ver"] is not None and agg_ver <= int(latest["max_ver"]):
            return ConsumeDecision(
                accepted=False,
                reason=f"dropped:stale_version({agg_ver}<={latest['max_ver']})",
                event_id=event_id,
                aggregate_id=agg_id,
                aggregate_version=agg_ver,
            )

        if handler is not None:
            handler(envelope)

        now_iso = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%fZ")
        self.conn.execute(
            """
            INSERT INTO evt_consumed (consumer_code, event_id, aggregate_version, completed_at)
            VALUES (?, ?, ?, ?)
            """,
            (self.consumer_code, event_id, agg_ver, now_iso),
        )
        self.conn.commit()
        return ConsumeDecision(
            accepted=True,
            reason="consumed",
            event_id=event_id,
            aggregate_id=agg_id,
            aggregate_version=agg_ver,
        )
