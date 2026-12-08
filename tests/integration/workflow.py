"""以真实 broker 和数据面入口串联采集、事实事务与搜索投影。"""
import json
import os
import subprocess
import sys
import time
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlencode
from uuid import uuid4

import pika
import pytest
from minio import Minio

from collector.admin_adapter import AdminCommandAdapter
from collector.scheduler.engine import Engine
from collector.scheduler.worker import Worker
from collector.sources import load_registry
from collector.sources.synthetic import SyntheticSource
from commons.config import Settings
from etl.clean import clean_batch
from etl.index.consumer import QUEUE
from etl.merge import Merger
from etl.merge.outbox import Publisher, RabbitTransport
from etl.models import Receipt
from integration.fixtures import (
    ADMIN, COLLECTION, COMMANDS, EXPECTED_TITLE, OUTPUT, await_result, record, sql_read,
    synthetic_record, synthetic_source,
)

PAGES = Path("data-plane/config/synthetic-pages.json")
REGISTRY = Path("data-plane/config/synthetic-sources.json")
SNAPSHOT_BUCKET = "c110-raw-snapshot"


@dataclass
class Collected:
    snapshots: list[tuple[str, Path]]
    task_id: str
    trace: str
    states: set[str]


class Collection:
    def __init__(self, gateway, broker, tmp_path):
        self.gateway = gateway
        self.broker = broker
        self.reviewer = gateway.login(ADMIN)
        self.clock = time.time()
        self.engine = Engine(Settings(db_path=tmp_path / "collector.db", snapshot_dir=tmp_path / "snapshots"),
                             clock=lambda: self.clock, jitter=lambda: 0.5)
        self.registry = load_registry(REGISTRY)
        self.source = self.registry.get("synthetic-paper")
        self.adapter = AdminCommandAdapter(self.engine, self.registry)
        self.emitted = set()
        self.states = set()

    def fetch_task(self, task_id, label):
        return self.gateway.request(label, f"{COLLECTION}/{task_id}", session=self.reviewer).require(200)

    def wait_task(self, task_id, state):
        self.states.add(state)
        return await_result(state, lambda: (
            task if (task := self.fetch_task(task_id, "collection-" + state.lower()))["status"] == state else None
        ))

    def command(self, task_id, event_type):
        def receive():
            delivery, _, payload = self.broker.basic_get(COMMANDS)
            if not delivery:
                return None
            decoded = json.loads(payload)
            assert decoded["eventType"] == event_type
            assert decoded["payload"]["taskId"] == task_id
            assert self.adapter.accept(decoded)
            self.broker.basic_ack(delivery.delivery_tag)
            record("rabbit-command", eventId=decoded["eventId"], eventType=event_type, taskId=task_id,
                   traceId=decoded["traceId"])
            return decoded

        return await_result(event_type, receive)

    def create(self):
        reply = self.gateway.request("collection-create", COLLECTION, method="POST", session=self.reviewer,
                                     headers={"Idempotency-Key": uuid4().hex}, body={
                                         "sourceId": "synthetic-paper", "mode": "full",
                                         "windowStart": None, "windowEnd": None,
                                     })
        task = reply.require(202)
        task_id = task["id"]
        assert reply.headers["Location"] == f"{COLLECTION}/{task_id}"
        self.wait_task(task_id, "PENDING")
        command = self.command(task_id, "collection.task.requested")
        assert command["traceId"] == reply.trace
        return task_id, reply.trace

    def publish(self, task_id):
        state_of = {"collection.task.started": "RUNNING", "collection.task.finished": "SUCCESS",
                    "collection.task.stop.ack": "STOPPED"}
        for event in self.engine.events():
            if event.eventId in self.emitted:
                continue
            self.broker.basic_publish("scholaris.events", event.eventType,
                                      event.model_dump_json().encode(), mandatory=True,
                                      properties=pika.BasicProperties(content_type="application/json", delivery_mode=2))
            self.emitted.add(event.eventId)
            record("rabbit-receipt", taskId=task_id, eventId=event.eventId, eventType=event.eventType, traceId=event.traceId)
            expected = state_of.get(event.eventType)
            if event.eventType == "collection.task.failed":
                expected = "RETRYING" if event.payload["retryable"] else "FAILED"
            if expected:
                self.wait_task(task_id, expected)

    def execute(self, task_id, pages=PAGES):
        worker = Worker(self.engine, self.source, SyntheticSource(pages))
        for _ in range(25):
            wait = worker.step(task_id)
            self.publish(task_id)
            current = self.engine.get(task_id)
            if current.state.value in {"SUCCESS", "FAILED", "STOPPED"}:
                return current
            self.clock += max(wait, 0.05)
        pytest.fail("合成采集在预期步数内未结束")

    def stop(self, task_id):
        task = self.fetch_task(task_id, "collection-before-stop")
        self.gateway.request("collection-stop", f"{COLLECTION}/{task_id}/actions", session=self.reviewer,
                             method="POST", headers={"Idempotency-Key": uuid4().hex},
                             body={"action": "stop", "version": task["version"], "reason": "C1-10 合成停止"}).require(202)
        self.command(task_id, "collection.task.stop")
        return self.execute(task_id)


@pytest.fixture(scope="session")
def collected(gateway, broker, tmp_path_factory):
    scratch = tmp_path_factory.mktemp("collect")
    pages = json.loads(PAGES.read_text(encoding="utf-8"))
    # 公共和私有样本代表不同成果，避开已批准的近标题、异 DOI 人工核对路径。
    pages["page-2"]["records"][0]["title"] = "SYNTHETIC 海岸水文遥感定标检验"
    success_pages = scratch / "distinct-papers.json"
    success_pages.write_text(json.dumps(pages, ensure_ascii=False), encoding="utf-8")
    flow = Collection(gateway, broker, scratch)
    task, trace = flow.create()
    success = flow.execute(task, success_pages)
    assert success.state.value == "SUCCESS"
    observed = flow.wait_task(task, "SUCCESS")
    assert observed["resultStatus"] == "partial_success"
    assert observed["fetched"] == 2 and observed["failed"] == 1

    permanent = json.loads(PAGES.read_text(encoding="utf-8"))
    permanent["page-1"]["failures"] = ["permanent"]
    failed_page = scratch / "permanent.json"
    failed_page.write_text(json.dumps(permanent, ensure_ascii=False), encoding="utf-8")
    failed, _ = flow.create()
    assert flow.execute(failed, failed_page).state.value == "FAILED"
    stopped, _ = flow.create()
    assert flow.stop(stopped).state.value == "STOPPED"

    paths = [(shard.shard_id, Path(shard.snapshot_path)) for shard in success.shards]
    assert len(paths) == 2 and all(path.is_file() for _, path in paths)
    record("collection-evidence", taskId=task, traceId=trace, states=sorted(flow.states),
           resultStatus=observed["resultStatus"], shards=[shard for shard, _ in paths])
    return Collected(paths, task, trace, flow.states)


@pytest.fixture(scope="session")
def ingested(database, collected, index):
    source = synthetic_source()
    merger = Merger(database, formal=False)
    storage = Minio("minio:9000", access_key="c110-storage", secret_key=os.environ["ASP_C110_OSS_PASSWORD"], secure=False)
    assert not storage.bucket_exists(SNAPSHOT_BUCKET), "请重置本次项目的对象存储卷"
    storage.make_bucket(SNAPSHOT_BUCKET)
    output_ids = set()
    for shard, path in collected.snapshots:
        key = f"collector/{collected.task_id}/{shard}.json"
        storage.fput_object(SNAPSHOT_BUCKET, key, str(path), content_type="application/json")
        response = storage.get_object(SNAPSHOT_BUCKET, key)
        try:
            snapshot = response.read()
        finally:
            response.close()
            response.release_conn()
        assert snapshot == path.read_bytes()
        document = json.loads(snapshot)
        assert document["synthetic"] is True
        records = [synthetic_record(row, source_version=2, snapshot_key=key) for row in document["records"]]
        cleaned = clean_batch(records, source, formal=False)
        assert len(cleaned.records) == len(records)
        receipt = Receipt(event_id=uuid4().hex, task_id=collected.task_id, shard_id=shard, trace_id=collected.trace)
        result = merger.apply(cleaned.records, receipt)
        assert result.created + result.updated == len(records)
        assert merger.apply(cleaned.records, receipt).replayed
        output_ids.update(map(str, result.output_ids))

    with sql_read(database) as sql:
        sql.execute("SELECT id,title,is_public,version FROM out_output ORDER BY id")
        rows = sql.fetchall()
        sql.execute("""SELECT event_id,aggregate_id,aggregate_version FROM evt_outbox
                    WHERE event_type='output.ingested' AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.traceId'))=%s""",
                    (collected.trace,))
        events = sql.fetchall()
    assert len(rows) == len(events) == 2
    visible = next(row for row in rows if str(row["id"]) == OUTPUT)
    assert visible["is_public"] and visible["version"] == 2 and visible["title"] == EXPECTED_TITLE
    assert {event["aggregate_id"] for event in events} == output_ids
    record("etl-evidence", traceId=collected.trace, taskId=collected.task_id, facts=rows, outbox=events)
    # 使用固定 C1-06 提交中的 ETL 发布入口，从同一事务事实生成详情所需快照。
    target = Path("/references/public.json")
    subprocess.run([sys.executable, "/run/c110/publish-references.py", "--output", str(target)],
                   check=True, timeout=30)
    record("output-references", traceId=collected.trace, outputId=OUTPUT, snapshot=target.name)
    return events


@pytest.fixture(scope="session")
def projected(database, broker, index, ingested, gateway, tmp_path_factory):
    tmp = tmp_path_factory.mktemp("index")
    with (tmp / "index.log").open("wb") as log:
        process = subprocess.Popen([sys.executable, "-m", "etl.index", "consume"], stdout=log, stderr=subprocess.STDOUT,
                                   env=os.environ.copy())
        try:
            def consumer_ready():
                assert process.poll() is None, "真实索引消费者提前退出"
                channel = broker.connection.channel()
                try:
                    return channel.queue_declare(QUEUE, passive=True).method.consumer_count > 0
                except pika.exceptions.ChannelClosedByBroker as failure:
                    assert failure.reply_code == 404
                    return False
                finally:
                    if channel.is_open:
                        channel.close()

            await_result("真实 RabbitMQ 索引消费者", consumer_ready)
            transport = RabbitTransport()
            try:
                assert Publisher(database, transport).run_once() == len(ingested) + 1  # 含初始公开夹具的事件
            finally:
                transport.close()
            query = urlencode({"q": EXPECTED_TITLE, "size": 10})
            def search():
                reply = gateway.request("search-index-poll", "/api/v1/search/outputs?" + query)
                data = reply.require(200)
                return next((item for item in data["items"] if item["id"] == OUTPUT and item["title"] == EXPECTED_TITLE), None)

            result = await_result("网关检索到更新后的公开成果", search, 45)
            with sql_read(database) as sql:
                sql.execute("SELECT COUNT(*) AS n FROM evt_outbox WHERE event_type='output.ingested' AND published_at IS NOT NULL")
                assert sql.fetchone()["n"] == len(ingested) + 1
            record("projection-evidence", alias="asp_outputs", activeIndex=index.es.active(), outputId=OUTPUT,
                   eventIds=[item["event_id"] for item in ingested], title=EXPECTED_TITLE)
            return result
        finally:
            process.terminate()
            process.wait(timeout=10)
            log.flush()
            (Path("/evidence") / "index-consumer.log").write_bytes((tmp / "index.log").read_bytes())
