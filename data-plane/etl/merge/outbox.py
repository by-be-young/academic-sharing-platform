"""至少一次 Outbox：仅发布已提交事件，收到 broker confirm 后标记发送。"""
import json
import os
from typing import Callable, Protocol

from etl.events import GovernanceEvent, OutputEvent
from etl.merge.database import Database
from etl.merge import now


class Transport(Protocol):
    def publish(self, event: OutputEvent | GovernanceEvent) -> bool:
        """只有可靠发布确认才返回 True；失败抛异常或返回 False。"""
        ...


class Publisher:
    def __init__(self, database: Database, transport: Transport, *, checkpoint: Callable[[], None] = lambda: None):
        self.database, self.transport, self.checkpoint = database, transport, checkpoint

    def run_once(self, limit: int = 1000) -> int:
        """逐条确认；发布后标记前中断允许重复发送，eventId 保持不变。"""
        published = 0
        with self.database.transaction() as db:
            rows = db.all("SELECT * FROM evt_outbox WHERE published_at IS NULL ORDER BY created_at,event_id LIMIT ?", (limit,))
        for row in rows:
            payload = row["payload"] if isinstance(row["payload"], str) else json.dumps(row["payload"])
            model = GovernanceEvent if row["event_type"] == "governance.applied" else OutputEvent
            event = model.model_validate_json(payload)
            if not self.transport.publish(event):
                raise ConnectionError("消息未获发布确认，保留 Outbox 待重试")
            self.checkpoint()
            with self.database.transaction() as db:
                db.execute("UPDATE evt_outbox SET published_at=? WHERE event_id=? AND published_at IS NULL", (now(), event.eventId))
                published += 1
        return published


class RabbitTransport:
    """使用部署提供的既有 exchange，不自动声明生产拓扑或读取 .env 文件。"""
    def __init__(self):
        import pika
        self.pika = pika
        self.connection = pika.BlockingConnection(pika.ConnectionParameters(
            host=os.environ["ASP_ETL_MQ_HOST"], port=int(os.environ["ASP_ETL_MQ_PORT"]),
            virtual_host=os.environ["ASP_ETL_MQ_VHOST"],
            credentials=pika.PlainCredentials(os.environ["ASP_ETL_MQ_USER"], os.environ["ASP_ETL_MQ_PASSWORD"]),
            blocked_connection_timeout=30, socket_timeout=10))
        self.channel = self.connection.channel()
        self.channel.confirm_delivery()

    def publish(self, event: OutputEvent | GovernanceEvent) -> bool:
        self.channel.basic_publish(exchange=os.environ["ASP_ETL_MQ_EXCHANGE"], routing_key=event.eventType,
                                   body=event.model_dump_json().encode("utf-8"), mandatory=True,
                                   properties=self.pika.BasicProperties(content_type="application/json", delivery_mode=2,
                                                                        message_id=event.eventId, correlation_id=event.traceId))
        # Pika BlockingChannel 在 nack/不可路由时抛异常，正常返回表示确认。
        return True

    def close(self) -> None:
        self.connection.close()
