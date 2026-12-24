"""验证成果公开投影、版本处理和消息失败决策。"""
import json
from unittest.mock import Mock

import pytest

from etl.events import GovernanceEvent, OutputEvent
from etl.index.consumer import deliver, deliver_governance
from etl.index.elasticsearch import Elasticsearch, EsError, same_projection
from etl.index.facts import load
from etl.index.operations import FactUnavailable, InvalidEvent, OutputIndex


def event(key: int = 101, version: int = 1, output_type: str = "paper",
          change: str = "created") -> OutputEvent:
    return OutputEvent.model_validate({
        "eventId": f"fixture-{key}-{version}", "eventType": "output.ingested",
        "occurredAt": "2026-12-05T00:00:00Z", "version": 1, "producer": "etl-merge", "traceId": "fixture",
        "payload": {"outputId": str(key), "outputVersion": version, "type": output_type,
                    "sourceIds": [], "scholarIds": [], "change": change},
    })


def test_old_index_documents_can_be_reconciled_without_optional_watermark():
    published = {"output_id": "101", "title": "已发布", "updated_at": "2026-12-06T00:00:00Z"}
    assert same_projection({"output_id": "101", "title": "已发布"}, published)
    assert not same_projection({"output_id": "101", "title": "其他名称"}, published)
    assert not same_projection({**published, "updated_at": "2026-12-05T00:00:00Z"}, published)


def test_private_and_deleted_facts_preserve_version_without_public_fields(etl_database):
    with etl_database.transaction() as db:
        db.execute("INSERT INTO out_output (id,output_type,title,version) VALUES (101,'paper','私有标题',2)")
        projection = load(db, 101)
        assert projection.version == 2
        assert projection.document == {"output_id": "101", "output_type": "paper", "is_deleted": True}
    es = Mock()
    es.active.return_value = "asp_outputs_v1"
    index = OutputIndex(etl_database, es)
    index.consume(event())
    es.write.assert_not_called()
    with pytest.raises(InvalidEvent, match="类型"):
        index.consume(event(version=2, output_type="patent"))
    index.consume(event(version=2, change="removed"))
    es.write.assert_called_once_with("asp_outputs_v1", projection)


def test_retry_then_ack_and_dead_letter_decisions():
    body = event().model_dump_json().encode()
    index = Mock()
    sleep = Mock()
    index.consume.side_effect = [EsError(503, {}), EsError(429, {}), None]
    assert deliver(index.consume, body, sleep)
    assert [call.args[0] for call in sleep.call_args_list] == [1, 2]

    index.reset_mock()
    sleep.reset_mock()
    index.consume.side_effect = EsError(503, {})
    assert not deliver(index.consume, body, sleep)
    assert index.consume.call_count == 6
    assert [call.args[0] for call in sleep.call_args_list] == [1, 2, 4, 8, 16]

    index.reset_mock()
    sleep.reset_mock()
    assert not deliver(index.consume, body.replace(b'"version":1', b'"version":2'), sleep)
    index.consume.assert_not_called()
    index.consume.side_effect = EsError(400, {})
    assert not deliver(index.consume, body, sleep)
    index.consume.assert_called_once()
    sleep.assert_not_called()


def governance_event(ids: list[str]) -> GovernanceEvent:
    return GovernanceEvent.model_validate({
        "eventId": "gov-fixture-1", "eventType": "governance.applied",
        "occurredAt": "2026-12-05T00:00:00Z", "version": 1, "producer": "admin", "traceId": "fixture",
        "payload": {"governanceId": "gov-1", "governanceVersion": 1, "auditId": "audit-1",
                    "affectedOutputIds": ids, "affectedScholarIds": []},
    })


def test_governance_event_reloads_affected_outputs_and_revokes_public_projection(etl_database):
    with etl_database.transaction() as db:
        db.execute("""INSERT INTO out_output (id,output_type,title,related_year,related_month,related_date,
                      date_precision,content_hash,deleted,is_public,is_simulated,version,updated_at)
                      VALUES (101,'paper','治理前公开',2024,1,'2024-01-01','day','hash',0,1,0,2,
                      '2026-12-05T00:00:00Z')""")
        db.execute("""INSERT INTO out_paper (output_id,doi,venue,abstract,keywords,citation_count)
                      VALUES (101,'10.1/gov','期刊','摘要','[]',1)""")
    es = Mock()
    es.active.return_value = "asp_outputs_v1"
    index = OutputIndex(etl_database, es)
    index.consume_governance(governance_event(["101"]))
    public = es.write.call_args.args[1]
    assert public.document["title"] == "治理前公开" and public.document["is_deleted"] is False
    # 同版本治理将公开改为私有后，必须按最新事实重新投影为带版本水位的隐藏标记。
    with etl_database.transaction() as db:
        db.execute("UPDATE out_output SET is_public=0 WHERE id=101")
    index.consume_governance(governance_event(["101"]))
    hidden = es.write.call_args.args[1]
    assert hidden.version == 2
    assert hidden.document == {"output_id": "101", "output_type": "paper", "is_deleted": True,
                               "updated_at": "2026-12-05T00:00:00Z"}
    with pytest.raises(InvalidEvent, match="标识"):
        index.consume_governance(governance_event(["abc"]))
    es.active.return_value = None
    with pytest.raises(FactUnavailable, match="尚未发布"):
        index.consume_governance(governance_event(["101"]))


def test_governance_retry_and_dead_letter_share_output_semantics():
    body = governance_event(["101"]).model_dump_json().encode()
    project = Mock()
    sleep = Mock()
    project.side_effect = [EsError(503, {}), EsError(429, {}), None]
    assert deliver_governance(project, body, sleep)
    assert [call.args[0] for call in sleep.call_args_list] == [1, 2]

    project.reset_mock()
    sleep.reset_mock()
    project.side_effect = EsError(400, {})
    assert not deliver_governance(project, body, sleep)
    project.assert_called_once()
    sleep.assert_not_called()

    project.reset_mock()
    assert not deliver_governance(project, b"not-json", sleep)
    project.assert_not_called()


def test_single_node_index_creation_disables_replicas(tmp_path):
    template = tmp_path / "template.json"
    template.write_text(json.dumps({
        "index_patterns": ["asp_outputs_v*"],
        "template": {"settings": {"number_of_replicas": 1}, "aliases": {"asp_outputs": {}}},
    }), encoding="utf-8")
    es = Elasticsearch("http://es:9200")
    calls = []

    def request(method, path, data=None):
        calls.append((method, path, data))
        if path.startswith("/_resolve/index/"):
            return {"indices": []}
        if path == "/_cluster/health":
            return {"number_of_data_nodes": 1}
        return {"acknowledged": True, "shards_acknowledged": True}

    es.request = request
    es.create("asp_outputs_v1", template)

    created = calls[-1]
    assert created[1] == "/asp_outputs_v1?wait_for_active_shards=1"
    assert created[2]["settings"] == {"number_of_replicas": 0}
