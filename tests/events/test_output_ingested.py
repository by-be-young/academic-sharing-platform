"""output.ingested 事件契约校验、Outbox 投递重试与消费幂等测试（C1-04 / AsyncAPI v1.0）。"""

import re

from commons.config import EtlConfig
from commons.models import SourceSpec
from etl.clean import clean_record
from etl.merge import (
    EventConsumerIdempotencyGuard,
    MergeRepository,
    OutboxPublisher,
    merge_record,
)

_ID_RE = re.compile(r"^[A-Za-z0-9_-]{1,64}$")


def _src() -> SourceSpec:
    return SourceSpec(
        source_id=1,
        source_code="openalex",
        source_name="OpenAlex",
        robots_allowed=True,
        license="CC0",
        rate_limit=1.0,
    )


def _assert_matches_asyncapi_output_ingested(envelope: dict) -> None:
    """严格对照 contracts/events/scholaris.asyncapi.yaml 校验 EventEnvelope 与 OutputIngestedPayload。"""
    assert set(envelope.keys()) == {
        "eventId",
        "eventType",
        "occurredAt",
        "producer",
        "traceId",
        "version",
        "payload",
    }
    assert _ID_RE.match(envelope["eventId"])
    assert _ID_RE.match(envelope["traceId"])
    assert envelope["eventType"] == "output.ingested"
    assert envelope["producer"] == "etl-merge"
    assert envelope["version"] == 1
    assert envelope["occurredAt"].endswith("Z")

    p = envelope["payload"]
    assert set(p.keys()) == {
        "outputId",
        "outputVersion",
        "scholarIds",
        "type",
        "sourceIds",
        "change",
    }
    assert _ID_RE.match(p["outputId"])
    assert isinstance(p["outputVersion"], int) and p["outputVersion"] >= 1
    assert p["type"] in {"paper", "patent", "project", "award"}
    assert p["change"] in {"created", "updated", "removed"}
    assert all(_ID_RE.match(sid) for sid in p["scholarIds"])
    assert all(_ID_RE.match(src) for src in p["sourceIds"])


def test_outbox_event_matches_contract_and_replay_idempotency() -> None:
    repo = MergeRepository()
    src = _src()

    r1 = clean_record(
        {
            "external_id": "evt_1",
            "output_type": "paper",
            "title": "Event Contract Verification",
            "publish_date": "2025-07-01",
            "doi": "10.1000/evt.1",
            "source_url": "https://openalex.org/evt1",
            "fetched_at": "2026-12-04T00:00:00Z",
            "authors": [{"name": "Alice", "raw_affiliation": "BUAA"}],
        },
        src,
    )
    assert r1 is not None
    merge_record(repo, r1, src, task_id="t-evt", shard_id="s-1", trace_id="trace_evt_001")

    publisher = OutboxPublisher(repo.conn, EtlConfig(retry_max=3))
    pending = publisher.pending_events()
    assert len(pending) == 1
    _assert_matches_asyncapi_output_ingested(pending[0])

    # 模拟第 1 次投递失败、第 2 次恢复成功（SPEC-ETL-003 R6/P3）
    attempts = {"n": 0}
    delivered: list[dict] = []

    def flaky_sink(msg: dict) -> None:
        attempts["n"] += 1
        if attempts["n"] == 1:
            raise ConnectionError("broker temporary timeout")
        delivered.append(msg)

    pub_res = publisher.publish_pending(flaky_sink)
    assert len(pub_res.published) == 1
    assert len(pub_res.dead_lettered) == 0
    assert pub_res.attempts == 2
    assert publisher.pending_events() == []

    # 消费端按 eventId 幂等，重放不重复处理（SPEC-ETL-003 AC-5）
    guard = EventConsumerIdempotencyGuard(repo.conn, consumer_code="search-indexer")
    handled_count = {"n": 0}
    d1 = guard.process(delivered[0], handler=lambda _e: handled_count.__setitem__("n", handled_count["n"] + 1))
    d2 = guard.process(delivered[0], handler=lambda _e: handled_count.__setitem__("n", handled_count["n"] + 1))
    assert d1.accepted is True
    assert d2.accepted is False
    assert d2.reason == "ignored:duplicate_event_id"
    assert handled_count["n"] == 1


def test_consumer_rejects_out_of_order_stale_version() -> None:
    repo = MergeRepository()
    guard = EventConsumerIdempotencyGuard(repo.conn, consumer_code="stats-projector")

    v2_event = {
        "eventId": "evt_v2_001",
        "eventType": "output.ingested",
        "occurredAt": "2026-12-04T01:00:00Z",
        "producer": "etl-merge",
        "traceId": "trace_order_01",
        "version": 1,
        "payload": {
            "outputId": "out_99",
            "outputVersion": 2,
            "scholarIds": ["sch_1"],
            "type": "paper",
            "sourceIds": ["src_1"],
            "change": "updated",
        },
    }
    v1_stale_event = {
        **v2_event,
        "eventId": "evt_v1_late",
        "payload": {**v2_event["payload"], "outputVersion": 1, "change": "created"},
    }
    _assert_matches_asyncapi_output_ingested(v2_event)
    _assert_matches_asyncapi_output_ingested(v1_stale_event)

    # MySQL 基线只在 evt_outbox 保存 aggregate_id；evt_consumed 只保存事件 ID 与版本。
    for event in (v2_event, v1_stale_event):
        payload = event["payload"]
        repo.conn.execute(
            """
            INSERT INTO evt_outbox (event_id, aggregate_type, aggregate_id, aggregate_version,
                                    event_type, payload, created_at, published_at)
            VALUES (?, 'output', ?, ?, 'output.ingested', '{}', ?, ?)
            """,
            (
                event["eventId"],
                payload["outputId"],
                payload["outputVersion"],
                event["occurredAt"],
                event["occurredAt"],
            ),
        )
    repo.conn.commit()

    assert guard.process(v2_event).accepted is True
    stale_decision = guard.process(v1_stale_event)
    assert stale_decision.accepted is False
    assert stale_decision.reason.startswith("dropped:stale_version")


def test_outbox_dead_letter_after_max_retries() -> None:
    repo = MergeRepository()
    src = _src()
    rec = clean_record(
        {
            "external_id": "dlq_1",
            "output_type": "patent",
            "title": "DLQ Patent",
            "patent_no": "CN110000001A",
            "source_url": "https://p/1",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        src,
    )
    assert rec is not None
    merge_record(repo, rec, src, task_id="t-dlq", shard_id="s-1", trace_id="trace_dlq_01")

    publisher = OutboxPublisher(repo.conn, EtlConfig(retry_max=3))

    def always_fail(_msg: dict) -> None:
        raise RuntimeError("broker down")

    res = publisher.publish_pending(always_fail)
    assert res.attempts == 3
    assert len(res.published) == 0
    assert len(res.dead_lettered) == 1
    # 仍未标记 published_at，恢复后可重放
    assert len(publisher.pending_events()) == 1
