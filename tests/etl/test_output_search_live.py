"""使用独立 ES 8.15.3、打包后的 search-service 和可重复的合成事实进行验收。"""
import json
import os
import socket
import subprocess
import sys
from pathlib import Path
from time import monotonic, sleep
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import urlopen

import pytest

from etl.index.__main__ import TEMPLATE
from etl.index.consumer import DEAD_QUEUE, QUEUE
from etl.index.elasticsearch import Elasticsearch, EsError
from etl.index.facts import Projection
from etl.index.operations import OutputIndex
from test_output_index import event

ROOT = Path(__file__).resolve().parents[2]
JAR = ROOT / "services/search-service/target/search-service-0.1.0-SNAPSHOT.jar"


def eventually(action, timeout=30):
    deadline = monotonic() + timeout
    while monotonic() < deadline:
        try:
            if result := action():
                return result
        except URLError:
            pass
        sleep(0.2)
    pytest.fail(f"条件在 {timeout} 秒内未满足")


@pytest.fixture
def live_es():
    endpoint = os.environ.get("ASP_SEARCH_TEST_ES")
    if not endpoint:
        pytest.skip("设置 ASP_SEARCH_TEST_ES 为独立 ES 8.15.3 测试实例")
    es = Elasticsearch(endpoint)
    assert es.active() is None and not es.request("GET", "/_resolve/index/asp_outputs_v*")["indices"], (
        "此用例需要全新隔离索引空间")
    scholars = es.request("GET", "/_resolve/index/asp_scholars*")
    assert not scholars["indices"] and not scholars["aliases"], "此用例需要独立的学者索引空间"
    return es


@pytest.fixture
def search_origin(tmp_path, live_es):
    assert JAR.is_file(), "先执行 search-service Maven verify"
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    origin = f"http://127.0.0.1:{port}"
    log = tmp_path / "search.log"
    with log.open("wb") as output:
        process = subprocess.Popen(["java", "-jar", str(JAR)], stdout=output, stderr=subprocess.STDOUT,
                                   env={**os.environ, "ASP_SEARCH_BIND": "127.0.0.1",
                                        "ASP_SEARCH_PORT": str(port), "ASP_ES_ENDPOINT": live_es.endpoint,
                                        "ASP_ES_USER": "", "ASP_ES_PASSWORD": ""})
        try:
            def http(path):
                with urlopen(origin + path, timeout=8) as response:
                    body = json.load(response)
                    if path.startswith("/api/"):
                        assert response.headers["X-Trace-Id"] == body["traceId"]
                    return body

            eventually(lambda: http("/health/live"))
            yield origin
        finally:
            process.terminate()
            process.wait(timeout=10)


@pytest.fixture
def search_http(search_origin):
    """单服务回归保留查询参数和追踪头检查。"""
    def query(pairs):
        with urlopen(search_origin + "/api/v1/search/outputs?" + urlencode(pairs), timeout=8) as response:
            body = json.load(response)
            assert response.headers["X-Trace-Id"] == body["traceId"]
            return body["data"]
    return query


def add_sample(db, key, output_type, fields, institutions, *, public=True, year=2024, scholar_id=1):
    db.execute("""INSERT INTO out_output
               (id,output_type,title,related_year,date_precision,is_public,is_simulated,version)
               VALUES (?,?,?,?,?,?,1,1)""",
               (key, output_type, f"合成样本 {key}", year, "year" if year else "unknown", int(public)))
    if output_type == "paper":
        db.execute("INSERT INTO out_paper (output_id,citation_count) VALUES (?,?)", (key, 5))
    db.execute("INSERT INTO out_output_author (id,output_id,scholar_id,author_order) VALUES (?,?,?,1)",
               (key, key, scholar_id))
    for institution in institutions:
        db.execute("INSERT INTO out_output_author_institution VALUES (?,?)", (key, institution))
    for pos, field in enumerate(fields):
        db.execute("INSERT INTO out_output_field VALUES (?,?,'fixture',?)", (key, field, int(pos == 0)))


def publish_via_rabbit(database, es, output_event, tmp_path):
    """用实际 Outbox publisher、消费者和 quorum 死信队列观察最终写入。"""
    import pika

    from etl.merge.outbox import Publisher, RabbitTransport

    with database.transaction() as db:
        db.execute("""INSERT INTO evt_outbox VALUES (?,?,?,?,?,?,?,NULL)""",
                   (output_event.eventId, "output", output_event.payload.outputId,
                    output_event.payload.outputVersion, output_event.eventType,
                    output_event.model_dump_json(), "2026-12-05T00:00:00"))
    worker = """
import os
import sys
from pathlib import Path
from etl.index.consumer import run
from etl.index.elasticsearch import Elasticsearch
from etl.index.operations import OutputIndex
from etl.merge.database import Database
run(OutputIndex(Database(Path(sys.argv[1])), Elasticsearch(os.environ["ASP_SEARCH_TEST_ES"])))
"""
    with (tmp_path / "consumer.log").open("wb") as log:
        process = subprocess.Popen([sys.executable, "-c", worker, str(database.path)],
                                   stdout=log, stderr=subprocess.STDOUT)
        transport = RabbitTransport()
        try:
            def ready():
                assert process.poll() is None, (tmp_path / "consumer.log").read_text(encoding="utf-8")
                channel = transport.connection.channel()
                try:
                    return channel.queue_declare(QUEUE, passive=True).method.consumer_count > 0
                except pika.exceptions.ChannelClosedByBroker as error:
                    if error.reply_code != 404:
                        raise
                    return False
                finally:
                    if channel.is_open:
                        channel.close()

            eventually(ready)
            assert Publisher(database, transport).run_once() == 1
            assert transport.publish(output_event)  # 同一事件补投，消费者仍使用单一物理文档。
            invalid_body = b'{"eventType":"output.ingested","version":2}'
            transport.channel.basic_publish(os.environ["ASP_ETL_MQ_EXCHANGE"], "output.ingested",
                                            invalid_body, mandatory=True)

            def dead_letter():
                method, _, body = transport.channel.basic_get(DEAD_QUEUE, auto_ack=True)
                return body if method else None

            assert eventually(dead_letter) == invalid_body
            assert es.request("GET", "/asp_outputs_v3/_doc/110")["_version"] == 2
        finally:
            transport.close()
            process.terminate()
            process.wait(timeout=10)


FILTERS = [("type", "paper"), ("type", "patent"), ("field", "A"), ("field", "B"),
           ("institutionId", "11"), ("institutionId", "12"), ("yearFrom", 2024), ("yearTo", 2024)]
FACETS = [("facets", name) for name in ("type", "field", "institutionId", "year")]


def test_live_search_projection_switch_and_rollback(live_es, search_http, etl_database, tmp_path,
                                                    search_origin, engine, source, task):
    index = OutputIndex(etl_database, live_es)
    with pytest.raises(HTTPError) as unavailable:
        search_http([("type", "paper")])
    assert unavailable.value.code == 503
    assert json.load(unavailable.value)["code"] == 50301
    index.rebuild("asp_outputs_v1", ROOT / TEMPLATE, 2)
    scholar_template = (ROOT / TEMPLATE).with_name("asp_scholars.template.json")
    live_es.request("PUT", "/_index_template/asp_scholars",
                    json.loads(scholar_template.read_text(encoding="utf-8")))
    live_es.request("PUT", "/asp_scholars_v1", {})
    for scholar_id, state in ((1, "claimed"), (2, "unclaimed")):
        live_es.request("PUT", f"/asp_scholars_v1/_doc/{scholar_id}", {
            "scholar_id": str(scholar_id), "claim_status": state, "name": "林一",
            "institution_id": str(10 + scholar_id), "institution_name": [f"样本机构{10 + scholar_id}"],
            "field_codes": ["A" if scholar_id == 1 else "B"]})
    live_es.request("POST", "/asp_scholars_v1/_refresh")
    # 同名档案独立展示，两个认领状态均可进入目录。
    def directory(**params):
        url = search_origin + "/api/v1/search/scholars?" + urlencode(params, doseq=True)
        with urlopen(url, timeout=8) as reply:
            return json.load(reply)["data"]

    result = directory(q="林一", sort="name", size=110, facets=["field", "institutionId"])
    assert result["total"] == 2 and result["size"] == 100 and result["nextCursor"] is None
    assert [(r["id"], r["institutionNames"], r["claimState"]) for r in result["items"]] == [
        ("1", ["样本机构11"], "claimed"), ("2", ["样本机构12"], "unclaimed")]
    assert {f["name"]: len(f["buckets"]) for f in result["facets"]} == {"field": 2, "institutionId": 2}
    assert directory(q="林一", field=["B", "A"], institutionId="12")["items"][0]["id"] == "2"
    assert directory(q="林一", field="A", institutionId="12")["total"] == 0
    assert directory(q="林一", size=1, page=2)["items"][0]["id"] == "2"
    for invalid in ({}, {"q": "林一", "sort": "recency"}, {"q": "林一", "facets": "year"}):
        with pytest.raises(HTTPError) as error:
            directory(**invalid)
        assert error.value.code == 400
    with etl_database.transaction() as db:
        db.execute("INSERT INTO sch_scholar (id,display_name,name_norm) VALUES (1,'样本作者','样本作者')")
        db.execute("INSERT INTO sch_scholar (id,display_name,name_norm) VALUES (2,'作者乙','作者乙')")
        for field, code in enumerate("ABC", 1):
            db.execute("INSERT INTO sch_field(id,code,taxonomy_version) VALUES (?,?,'fixture')", (field, code))
        for institution in range(11, 14):
            db.execute("INSERT INTO sch_institution VALUES (?,?,?)",
                       (institution, f"样本机构{institution}", f"样本机构{institution}"))
        add_sample(db, 101, "paper", [1, 2], [11, 12])
        add_sample(db, 102, "patent", [2], [12], scholar_id=2)
        add_sample(db, 103, "paper", [1], [11])
        add_sample(db, 104, "paper", [1], [13])
        add_sample(db, 105, "patent", [3], [11])
        add_sample(db, 106, "project", [1], [11])
        add_sample(db, 107, "paper", [1], [11], public=False)
        add_sample(db, 108, "paper", [1], [11], year=None)
        add_sample(db, 109, "paper", [1], [11])
        db.execute("UPDATE out_output SET merged_into=101 WHERE id=109")

    types = {102: "patent", 105: "patent", 106: "project"}
    for key in range(101, 110):
        index.consume(event(key, output_type=types.get(key, "paper")))
    index.consume(event())
    live_es.verify_count("asp_outputs_v1", 9)

    # 同一真实查询在采集运行、确认停采和新任务启动后三次比对。
    from collector.models import State
    from collector.scheduler.worker import Worker
    from collector.sources.synthetic import SyntheticSource
    worker = Worker(engine, source, SyntheticSource(ROOT / source.mock_data_ref))
    worker.step("task")
    known = search_http([("field", "A")])["items"]
    assert {r["id"] for r in known} == {"101", "103", "104", "106", "108"}
    engine.action("task", "stop", "stop", engine.get("task").version, "operator")
    worker.step("task")
    assert engine.get("task").state == State.STOPPED
    for _ in range(3):
        assert search_http([("field", "A")])["items"] == known
    engine.create("again", source, ["page-1"], "trace-next", source.config_version)
    engine.start("again")
    assert search_http([("field", "A")])["items"] == known

    params = FILTERS + FACETS + [("size", 1)]
    first = search_http(params)
    assert first["total"] == 3
    assert first["items"][0]["id"] == "101"
    assert first["items"][0]["relatedDate"] == {"value": "2024", "precision": "year"}
    assert first["items"][0]["authors"][0]["institutionNames"] == ["样本机构11", "样本机构12"]
    assert first["items"][0]["authors"][0]["claimState"] == "claimed"
    assert search_http(params + [("page", 2)])["items"][0]["authors"][0]["claimState"] == "unclaimed"
    with_unknown_date = search_http([("type", "paper"), ("size", 20)])
    unknown = next(item for item in with_unknown_date["items"] if item["id"] == "108")
    assert unknown["relatedDate"] == {"value": None, "precision": "unknown"}
    assert {name: {b["value"]: b["count"] for b in buckets}
            for name, buckets in first["facets"].items()} == {
                "type": {"paper": 2, "patent": 1}, "field": {"A": 2, "B": 2},
                "institutionId": {"11": 2, "12": 2}, "year": {"2024": 3},
            }
    assert [search_http(params + [("page", page)])["items"][0]["id"] for page in (1, 2, 3)] == [
        "101", "102", "103"]
    assert search_http([("q", "合成样本"), ("type", "paper"), ("sort", "citations")])["items"][0]["id"] == "101"
    assert search_http(FILTERS + [("sort", "recency"), ("size", 10)])["total"] == 3

    with etl_database.transaction() as db:
        db.execute("UPDATE out_output SET version=2,title='合成新版本' WHERE id=101")
        add_sample(db, 110, "paper", [2], [11])
    index.consume(event(101, 2, change="updated"))
    index.consume(event())
    index.consume(event(101, 2, change="updated"))
    live_es.write("asp_outputs_v1", Projection("101", 1, {"title": "过时投影"}))
    current = live_es.request("GET", "/asp_outputs_v1/_doc/101")
    assert current["_version"] == 2 and current["_source"]["title"] == "合成新版本"

    class FailingAcknowledgement(Elasticsearch):
        def route(self, previous, target):
            super().route(previous, target)
            if target == "asp_outputs_v2":
                assert search_http(FILTERS)["total"] == 4
                raise EsError(503, {})  # 模拟服务端已提交、客户端未收到切换确认。

    with pytest.raises(EsError):
        live_es.route("asp_outputs_v1", "asp_outputs_v9999")
    assert live_es.active() == "asp_outputs_v1"
    failed = OutputIndex(etl_database, FailingAcknowledgement(live_es.endpoint))
    with pytest.raises(EsError, match="503"):
        failed.rebuild("asp_outputs_v2", ROOT / TEMPLATE, 2)
    assert live_es.active() == "asp_outputs_v1"
    assert search_http(FILTERS)["total"] == 3
    index.rebuild("asp_outputs_v3", ROOT / TEMPLATE, 2)
    assert live_es.active() == "asp_outputs_v3"
    assert search_http(FILTERS)["total"] == 4
    assert search_http(FILTERS + [("size", 10)])["items"][0]["title"] == "合成新版本"

    seen = ["101"]
    page = first
    while page["nextCursor"]:
        page = search_http(params + [("cursor", page["nextCursor"])])
        assert page["total"] == 3
        seen.extend(item["id"] for item in page["items"])
    assert seen == ["101", "102", "103"]

    with etl_database.transaction() as db:
        db.execute("UPDATE out_output SET version=2,deleted=1 WHERE id=110")
    removed = event(110, 2, change="removed")
    if os.environ.get("ASP_SEARCH_TEST_RABBIT") == "1":
        publish_via_rabbit(etl_database, live_es, removed, tmp_path)
    else:
        index.consume(removed)
    index.consume(event(110))
    index.rollback("asp_outputs_v3", "asp_outputs_v1", 2)
    assert live_es.active() == "asp_outputs_v1"
    assert search_http(FILTERS)["total"] == 3
    live_es.verify_count("asp_outputs_v1", 10)
    assert live_es.request("GET", "/asp_outputs_v1/_doc/110")["_source"]["is_deleted"]
    assert live_es.request("GET", "/_alias/asp_outputs")["asp_outputs_v1"]["aliases"]["asp_outputs"] == {
        "is_write_index": False}
    with pytest.raises(ValueError, match="版本"):
        index.rebuild("asp_outputs_v2", ROOT / TEMPLATE, 2)

    with pytest.raises(HTTPError) as invalid:
        search_http([("type", "paper"), ("cursor", "bad-token")])
    assert invalid.value.code == 400
    assert json.load(invalid.value)["code"] == 40001
