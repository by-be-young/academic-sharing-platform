"""RabbitMQ 集成层：拓扑声明、契约信封发布与消费（C1-10 最小闭环）。

拓扑约定（与 Java 端 admin/search 一致）：
- topic 交换机 ``scholaris.events``，routing key = eventType（AsyncAPI channel address）；
- 每个消费方一个持久队列，按订阅的 eventType 绑定；
- 队列挂死信交换机 ``scholaris.events.dlx``，重试耗尽或拒绝的消息进入 ``<queue>.dlq``；
- 发布使用持久化消息，messageId = eventId，消费端按 eventId 幂等。
"""

from __future__ import annotations

import json
import os
import time
from typing import Any, Callable

import pika

EXCHANGE = "scholaris.events"
DLX = "scholaris.events.dlx"

QUEUES: dict[str, list[str]] = {
    "admin.collection": [
        "collection.task.started",
        "collection.task.progress",
        "collection.task.finished",
        "collection.task.failed",
        "collection.shard.reported",
        "collection.task.stop.ack",
    ],
    "collector.commands": [
        "collection.task.requested",
        "collection.task.stop",
    ],
    "etl.merge.finished": [
        "collection.task.finished",
    ],
    "search.projection": [
        "output.ingested",
    ],
}

MAX_ATTEMPTS = 5


def connection_parameters() -> pika.ConnectionParameters:
    return pika.ConnectionParameters(
        host=os.environ.get("ASP_MQ_HOST", "scholaris-rabbitmq"),
        port=int(os.environ.get("ASP_MQ_PORT", "5672")),
        virtual_host=os.environ.get("ASP_MQ_VHOST", "/"),
        credentials=pika.PlainCredentials(
            os.environ.get("ASP_MQ_USER", "asp"),
            os.environ.get("ASP_MQ_PASSWORD", "asp_mq_password"),
        ),
        heartbeat=30,
        blocked_connection_timeout=30,
    )


def connect() -> pika.BlockingConnection:
    return pika.BlockingConnection(connection_parameters())


def declare_topology(channel: pika.adapters.blocking_connection.BlockingChannel) -> None:
    channel.exchange_declare(EXCHANGE, exchange_type="topic", durable=True)
    channel.exchange_declare(DLX, exchange_type="topic", durable=True)
    for queue, keys in QUEUES.items():
        channel.queue_declare(
            queue, durable=True,
            arguments={"x-dead-letter-exchange": DLX, "x-dead-letter-routing-key": f"{queue}.dead"},
        )
        channel.queue_declare(f"{queue}.dlq", durable=True)
        channel.queue_bind(f"{queue}.dlq", DLX, routing_key=f"{queue}.dead")
        for key in keys:
            channel.queue_bind(queue, EXCHANGE, routing_key=key)


def publish_envelope(channel: pika.adapters.blocking_connection.BlockingChannel, envelope: dict[str, Any]) -> None:
    """按契约信封发布；routing key = eventType，messageId = eventId。"""
    event_type = str(envelope["eventType"])
    channel.basic_publish(
        EXCHANGE,
        routing_key=event_type,
        body=json.dumps(envelope, ensure_ascii=False).encode("utf-8"),
        properties=pika.BasicProperties(
            content_type="application/json",
            delivery_mode=2,
            message_id=str(envelope["eventId"]),
            type=event_type,
            timestamp=int(time.time()),
        ),
        mandatory=True,
    )


def consume(
    queue: str,
    handler: Callable[[dict[str, Any]], None],
    *,
    connection: pika.BlockingConnection | None = None,
    on_dead: Callable[[dict[str, Any], str], None] | None = None,
) -> None:
    """阻塞消费：手动 ack；处理失败指数退避重试至多 5 次，耗尽后拒绝进死信。

    handler 抛异常视为可恢复失败；无法解析的消息直接拒绝进死信（契约投递策略）。
    """
    conn = connection if connection is not None else connect()
    channel = conn.channel()
    declare_topology(channel)
    channel.basic_qos(prefetch_count=1)

    def callback(ch, method, _properties, body):
        try:
            envelope = json.loads(body.decode("utf-8"))
            if not isinstance(envelope, dict) or envelope.get("version") != 1:
                raise ValueError("不支持的事件信封版本")
        except Exception as exc:  # 无法解析 → 直接隔离
            ch.basic_reject(method.delivery_tag, requeue=False)
            if on_dead is not None:
                on_dead({"raw": body.decode("utf-8", "replace")}, str(exc))
            return
        last_error = ""
        for attempt in range(1, MAX_ATTEMPTS + 1):
            try:
                handler(envelope)
                ch.basic_ack(method.delivery_tag)
                return
            except Exception as exc:
                last_error = str(exc)
                if attempt < MAX_ATTEMPTS:
                    time.sleep(min(0.2 * (2 ** (attempt - 1)), 3.0))
        ch.basic_reject(method.delivery_tag, requeue=False)
        if on_dead is not None:
            on_dead(envelope, last_error)

    channel.basic_consume(queue, callback, auto_ack=False)
    try:
        channel.start_consuming()
    finally:
        if connection is None:
            conn.close()