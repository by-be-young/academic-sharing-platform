"""RabbitMQ 投影消费者。持久写入后确认，暂时故障按指数退避重试。"""
import logging
import os
from typing import Callable

from pydantic import ValidationError

from etl.events import GovernanceEvent, OutputEvent
from etl.index.elasticsearch import EsError
from etl.index.operations import FactUnavailable, InvalidEvent, OutputIndex

QUEUE = "asp.search.output.ingested"
GOVERNANCE_QUEUE = "asp.search.governance.applied"
DEAD_QUEUE = QUEUE + ".dead"
GOVERNANCE_DEAD_QUEUE = GOVERNANCE_QUEUE + ".dead"
LOG = logging.getLogger(__name__)


def deliver(project: Callable[[OutputEvent], None], body: bytes, sleep: Callable[[float], None]) -> bool:
    """返回能否确认消息，格式无效或重试耗尽时由 broker 转入死信。"""
    try:
        event = OutputEvent.model_validate_json(body)
    except ValidationError:
        LOG.warning("隔离无法解析或不支持版本的 output.ingested")
        return False

    for attempt in range(6):
        try:
            project(event)
            return True
        except InvalidEvent:
            LOG.warning("隔离不符合成果事实的事件 eventId=%s", event.eventId)
            return False
        except (EsError, FactUnavailable, TimeoutError) as failure:
            if isinstance(failure, EsError) and failure.status not in (408, 429) and failure.status < 500:
                LOG.error("隔离 Elasticsearch 拒绝的事件 eventId=%s error=%s", event.eventId, failure)
                return False
            LOG.warning("成果投影暂时失败 eventId=%s attempt=%s error=%s", event.eventId, attempt + 1, failure)
            if attempt < 5:
                sleep(2**attempt)
    return False


def deliver_governance(project: Callable[[GovernanceEvent], None], body: bytes,
                       sleep: Callable[[float], None]) -> bool:
    """治理事件与成果事件共享重试/死信语义，永久错误不阻塞后续消息。"""
    try:
        event = GovernanceEvent.model_validate_json(body)
    except ValidationError:
        LOG.warning("隔离无法解析或不支持版本的 governance.applied")
        return False

    for attempt in range(6):
        try:
            project(event)
            return True
        except InvalidEvent:
            LOG.warning("隔离不符合成果事实的治理事件 eventId=%s", event.eventId)
            return False
        except (EsError, FactUnavailable, TimeoutError) as failure:
            if isinstance(failure, EsError) and failure.status not in (408, 429) and failure.status < 500:
                LOG.error("隔离 Elasticsearch 拒绝的治理事件 eventId=%s error=%s", event.eventId, failure)
                return False
            LOG.warning("治理投影暂时失败 eventId=%s attempt=%s error=%s", event.eventId, attempt + 1, failure)
            if attempt < 5:
                sleep(2**attempt)
    return False


def run(index: OutputIndex) -> None:
    import pika
    import pymysql

    connection = pika.BlockingConnection(pika.ConnectionParameters(
        host=os.environ["ASP_ETL_MQ_HOST"], port=int(os.environ["ASP_ETL_MQ_PORT"]),
        virtual_host=os.environ["ASP_ETL_MQ_VHOST"], heartbeat=120,
        credentials=pika.PlainCredentials(os.environ["ASP_ETL_MQ_USER"], os.environ["ASP_ETL_MQ_PASSWORD"]),
        blocked_connection_timeout=30, socket_timeout=10))
    try:
        channel = connection.channel()
        channel.queue_declare(DEAD_QUEUE, durable=True, arguments={"x-queue-type": "quorum"})
        channel.queue_declare(GOVERNANCE_DEAD_QUEUE, durable=True, arguments={"x-queue-type": "quorum"})
        channel.queue_declare(QUEUE, durable=True, arguments={
            "x-queue-type": "quorum", "x-overflow": "reject-publish", "x-delivery-limit": 6,
            "x-dead-letter-strategy": "at-least-once", "x-dead-letter-exchange": "",
            "x-dead-letter-routing-key": DEAD_QUEUE,
        })
        channel.queue_declare(GOVERNANCE_QUEUE, durable=True, arguments={
            "x-queue-type": "quorum", "x-overflow": "reject-publish", "x-delivery-limit": 6,
            "x-dead-letter-strategy": "at-least-once", "x-dead-letter-exchange": "",
            "x-dead-letter-routing-key": GOVERNANCE_DEAD_QUEUE,
        })
        channel.queue_bind(QUEUE, os.environ["ASP_ETL_MQ_EXCHANGE"], routing_key="output.ingested")
        channel.queue_bind(GOVERNANCE_QUEUE, os.environ["ASP_ETL_MQ_EXCHANGE"],
                           routing_key="governance.applied")
        channel.basic_qos(prefetch_count=1)

        def project(event: OutputEvent) -> None:
            try:
                index.consume(event)
            except pymysql.err.OperationalError as failure:
                raise FactUnavailable("成果事实数据库暂不可用") from failure

        def receive(channel, method, _properties, body):
            if deliver(project, body, connection.sleep):
                channel.basic_ack(method.delivery_tag)
            else:
                channel.basic_reject(method.delivery_tag, requeue=False)

        def project_governance(event: GovernanceEvent) -> None:
            try:
                index.consume_governance(event)
            except pymysql.err.OperationalError as failure:
                raise FactUnavailable("成果事实数据库暂不可用") from failure

        def receive_governance(channel, method, _properties, body):
            if deliver_governance(project_governance, body, connection.sleep):
                channel.basic_ack(method.delivery_tag)
            else:
                channel.basic_reject(method.delivery_tag, requeue=False)

        channel.basic_consume(QUEUE, receive)
        channel.basic_consume(GOVERNANCE_QUEUE, receive_governance)
        channel.start_consuming()
    finally:
        connection.close()
