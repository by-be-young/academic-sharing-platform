"""在全新 MySQL、RabbitMQ、ES 上比较断线补投与全量重建的结果。"""
import os
from datetime import datetime, timezone
from time import monotonic

import pytest

from etl.events import OutputEvent
from etl.index.facts import load
from etl.index.operations import OutputIndex
from etl.merge import Merger
from etl.merge.outbox import Publisher, RabbitTransport
from etl.models import CleanedRecord
from test_mysql import mysql_server, native_database, receipt
from test_output_search_live import ROOT, TEMPLATE, live_es

pytestmark = pytest.mark.skipif(os.getenv("ASP_C211_RECOVERY") != "1", reason="仅限独立三件套")


def test_recover_and_rebuild(native_database, etl_records, live_es):
    """断开发布连接，确认事实仍在，再以相同事件重复消费并逐字段对账。"""
    import pika

    db = native_database
    index = OutputIndex(db, live_es)
    index.rebuild("asp_outputs_v1", ROOT / TEMPLATE, 2)
    # 两个不同偏移跨日后指向同一 UTC 时刻。
    for i, stamp in enumerate(("2026-12-22T04:00:00+08:00", "2026-12-21T15:00:00-05:00")):
        etl_records[i] = CleanedRecord.model_validate({**etl_records[i].model_dump(), "fetched_at": stamp})
    started = monotonic()
    assert Merger(db, formal=False).apply(etl_records, receipt()).created == 4
    offline = RabbitTransport()
    offline.close()
    with pytest.raises(pika.exceptions.AMQPError):
        Publisher(db, offline).run_once()
    with db.transaction() as session:
        pending = {r["event_id"] for r in session.all("SELECT event_id FROM evt_outbox WHERE published_at IS NULL")}
        expected = {str(r["id"]): load(session, r["id"]) for r in session.all("SELECT id FROM out_output")}
        assert len(expected) == len(pending) == 4
        for record in etl_records[:2]:
            row = session.one("SELECT collected_at FROM out_source_record WHERE external_id=?", (record.external_id,))
            assert row["collected_at"] == datetime(2026, 12, 21, 20)
            assert record.model_dump(mode="json")["fetched_at"] == "2026-12-21T20:00:00Z"

    # 独占队列避免取走其他消费者的消息。确认落索引后才 ACK。
    transport = RabbitTransport()
    try:
        channel = transport.channel
        exchange = os.environ["ASP_ETL_MQ_EXCHANGE"]
        channel.exchange_declare(exchange, exchange_type="direct", auto_delete=True)
        queue = channel.queue_declare("", exclusive=True).method.queue
        channel.queue_bind(queue, exchange, routing_key="output.ingested")
        assert Publisher(db, transport).run_once() == 4
        for _ in range(4):
            method, props, body = channel.basic_get(queue)
            event = OutputEvent.model_validate_json(body)
            assert props.message_id == event.eventId
            pending.remove(event.eventId)
            assert props.correlation_id == event.traceId == receipt().trace_id
            assert event.occurredAt.tzinfo == timezone.utc or event.occurredAt.utcoffset().total_seconds() == 0
            index.consume(event)
            index.consume(event)
            channel.basic_ack(method.delivery_tag)
        assert not pending and Publisher(db, transport).run_once() == 0
    finally:
        transport.close()

    for target in ("asp_outputs_v1", "asp_outputs_v2"):
        if target.endswith("v2"):
            index.rebuild(target, ROOT / TEMPLATE, 2)
        assert live_es.active() == target
        live_es.verify_count(target, 4)
        for key, projection in expected.items():
            hit = live_es.request("GET", f"/asp_outputs/_doc/{key}")
            assert hit["_version"] == projection.version
            assert hit["_source"] == projection.document
        print(f"{target} 4/4 matched in {monotonic() - started:.2f}s")
