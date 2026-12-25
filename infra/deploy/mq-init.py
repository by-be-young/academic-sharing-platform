"""为单 ECS 部署预建 RabbitMQ 拓扑。

创建 durable topic exchange、管理回执队列与采集命令队列，并绑定路由键；
服务与数据面进程不自行声明共享拓扑，重复执行幂等。
"""
import os

import pika

EXCHANGE = os.environ.get("ASP_ETL_MQ_EXCHANGE", "scholaris.events")
RECEIPTS = os.environ.get("ASP_ADMIN_MQ_RECEIPTS_QUEUE", "asp.admin.receipts")
COMMANDS = os.environ.get("ASP_COLLECTOR_COMMANDS_QUEUE", "asp.collector.commands")

RECEIPT_ROUTING_KEYS = (
    "collection.task.started",
    "collection.task.progress",
    "collection.task.failed",
    "collection.task.finished",
    "collection.task.stop.ack",
    "collection.shard.reported",
)
COMMAND_ROUTING_KEYS = (
    "collection.task.requested",
    "collection.task.stop",
)


def main() -> None:
    params = pika.ConnectionParameters(
        host=os.environ["ASP_ETL_MQ_HOST"],
        port=int(os.environ.get("ASP_ETL_MQ_PORT", "5672")),
        virtual_host=os.environ.get("ASP_ETL_MQ_VHOST", "/"),
        credentials=pika.PlainCredentials(
            os.environ["ASP_ETL_MQ_USER"], os.environ["ASP_ETL_MQ_PASSWORD"]
        ),
        connection_attempts=12,
        retry_delay=2,
        heartbeat=60,
    )
    connection = pika.BlockingConnection(params)
    try:
        channel = connection.channel()
        channel.exchange_declare(exchange=EXCHANGE, exchange_type="topic", durable=True)
        for queue, routing_keys in (
            (RECEIPTS, RECEIPT_ROUTING_KEYS),
            (COMMANDS, COMMAND_ROUTING_KEYS),
        ):
            channel.queue_declare(queue=queue, durable=True)
            for routing_key in routing_keys:
                channel.queue_bind(queue=queue, exchange=EXCHANGE, routing_key=routing_key)
    finally:
        connection.close()


if __name__ == "__main__":
    main()