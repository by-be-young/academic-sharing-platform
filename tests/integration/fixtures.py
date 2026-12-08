"""C1-10 独占环境的数据工厂、角色会话及脱敏取证。"""
import json
import os
import re
import time
from contextlib import contextmanager
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from uuid import uuid4

import bcrypt
import pika
import pytest

from etl.index.__main__ import TEMPLATE
from etl.clean import clean_batch
from etl.index.elasticsearch import Elasticsearch
from etl.index.operations import OutputIndex
from etl.merge import Merger, identifier
from etl.merge.database import Database
from etl.models import Receipt, SourceSpec

GATEWAY = "http://gateway:8080"
ORIGIN = "https://c110.invalid"
EVIDENCE = Path("/evidence") / "trace.jsonl"
COMMANDS = "c110.collector.commands"
RECEIPTS = "c110.admin.receipts"
APPLICANT = "c110-applicant"
OTHER = "c110-other"
ADMIN = "c110-reviewer"
SCHOLAR = "2001"
DOI = "10.9999/c110-synthetic-visible"
SOURCE_ID = 9001
OUTPUT = str(identifier("output", SOURCE_ID, "1"))
EXPECTED_TITLE = "SYNTHETIC 合成采集论文一"
COLLECTION = "/api/v1/admin/collection/tasks"


def record(kind: str, **fields: Any) -> None:
    with EVIDENCE.open("a", encoding="utf-8") as target:
        target.write(json.dumps({"kind": kind, **fields}, ensure_ascii=False, default=str) + "\n")


def await_result(label: str, callback: Callable, timeout: float = 30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        value = callback()
        if value:
            return value
        time.sleep(0.25)
    pytest.fail(f"等待 {label} 超时（{timeout:g}s）")


@dataclass(repr=False)
class Session:
    access: str
    cookie: str
    csrf: str
    identity: dict

    def refresh_headers(self) -> dict[str, str]:
        return {"Cookie": self.cookie, "Origin": ORIGIN, "X-CSRF-Token": self.csrf}


@dataclass(repr=False)
class Reply:
    status: int
    body: Any
    headers: Any
    trace: str

    def require(self, status: int):
        code = self.body.get("code") if isinstance(self.body, dict) else None
        assert self.status == status, f"HTTP {self.status}，预期 {status}，业务码 {code}，traceId={self.trace}"
        if isinstance(self.body, dict):
            assert self.body.get("traceId") == self.trace
        return self.body.get("data") if isinstance(self.body, dict) else self.body


class Gateway:
    def request(self, label: str, path: str, *, method: str = "GET", body=None,
                session: Session | None = None, headers: dict[str, str] | None = None) -> Reply:
        assert path.startswith("/") and not path.startswith("//")
        trace = "c110-" + uuid4().hex
        request_headers = {"X-Trace-Id": trace}
        if isinstance(body, dict):
            request_headers["Content-Type"] = "application/json"
            body = json.dumps(body, ensure_ascii=False).encode()
        if session:
            request_headers["Authorization"] = "Bearer " + session.access
        request_headers.update(headers or {})
        request = Request(GATEWAY + path, data=body, method=method, headers=request_headers)
        try:
            response = urlopen(request, timeout=10)
        except HTTPError as error:
            response = error
        with response:
            payload = response.read()
            if response.headers.get_content_type() == "application/json":
                payload = json.loads(payload)
            assert response.headers.get("X-Trace-Id") == trace, f"服务追踪头不一致 {trace}"
            record("gateway", step=label, method=method, path=path.split("?", 1)[0],
                   status=response.status, traceId=trace)
            return Reply(response.status, payload, response.headers, trace)

    def login(self, user: str) -> Session:
        reply = self.request("login", "/api/v1/auth/login", method="POST",
                             body={"username": user, "password": os.environ["ASP_C110_ACCOUNT_PASSWORD"]})
        return self.read_session(reply)

    @staticmethod
    def read_session(reply: Reply) -> Session:
        data = reply.require(200)
        cookie = reply.headers["Set-Cookie"]
        assert all(attribute in cookie for attribute in ("Secure", "HttpOnly", "SameSite=Strict"))
        return Session(data["accessToken"], cookie.split(";", 1)[0], data["csrfToken"], data["identity"])


def assert_isolated() -> None:
    assert re.fullmatch(r"c110-[a-f0-9]{12}", os.environ.get("ASP_C110_PROJECT", "")), "请使用隔离 Compose 入口"
    expected = {
        "ASP_ETL_MYSQL_HOST": "mysql",
        "ASP_ETL_MYSQL_DATABASE": "c110_acceptance",
        "ASP_ETL_MYSQL_USER": "c110",
        "ASP_ETL_MQ_HOST": "rabbitmq",
        "ASP_ETL_MQ_VHOST": "c110",
        "ASP_ES_ENDPOINT": "http://elasticsearch:9200",
    }
    assert all(os.environ.get(key) == value for key, value in expected.items()), "拒绝连接隔离网络外的服务"


@contextmanager
def sql_read(database: Database):
    """事务事实仅用只读 SQL 取证。"""
    connection = database.connect()
    try:
        with connection.cursor() as cursor:
            cursor.execute("START TRANSACTION READ ONLY")
            yield cursor
    finally:
        connection.rollback()
        connection.close()


def seed_data(database: Database) -> None:
    """在空的隔离库配置测试账号、角色、来源和已有公开成果。"""
    password_hash = bcrypt.hashpw(os.environ["ASP_C110_ACCOUNT_PASSWORD"].encode(), bcrypt.gensalt()).decode()
    with database.transaction() as sql:
        assert sql.one("SELECT DATABASE() AS name")["name"] == "c110_acceptance"
        assert sql.one("SELECT COUNT(*) AS n FROM sys_user")["n"] == 0, "请先重置本次隔离项目"
        assert sql.one("SELECT COUNT(*) AS n FROM out_output")["n"] == 0
        for id_, username in [(1001, APPLICANT), (1002, OTHER), (1003, ADMIN)]:
            sql.execute("INSERT INTO sys_user(id,username,password_hash) VALUES(?,?,?)", (id_, username, password_hash))
        sql.execute("INSERT INTO sys_role(id,code,name) VALUES(1101,'c110-reviewer','C1-10验收审核员')")
        for permission in ("claim:review", "collection:manage"):
            sql.execute("INSERT INTO sys_role_permission VALUES(1101,?)", (permission,))
        sql.execute("INSERT INTO sys_user_role(id,account_id,role_id) VALUES(1201,1003,1101)")
        sql.execute("INSERT INTO sch_scholar(id,display_name,name_norm,orcid) VALUES(2001,'验收学者','验收学者','0000-0002-1825-0097')")
        sql.execute("INSERT INTO sch_field(id,taxonomy_version,code,name,depth) VALUES(2101,'c110','C110','验收领域',1)")
        sql.execute("INSERT INTO sch_scholar_field VALUES(2001,2101)")
        sql.execute("""INSERT INTO col_source(id,name,robots_allowed,license,rate_limit,config_version,permission_status)
                    VALUES(9001,'SYNTHETIC C1-10',TRUE,'CC0-1.0',0.1,'synthetic-v1','approved')""")
    # 用真实归并建立可核对的历史事实和归一快照，再为初始夹具配置公开标志。
    baseline = synthetic_record({
        "source_url": "https://scholaris.invalid/paper/1", "title": "SYNTHETIC C1-10 初版",
        "fetched_at": "2026-12-01T00:00:00Z", "synthetic": True,
    }, source_version=1)
    result = Merger(database, formal=False).apply(
        clean_batch([baseline], synthetic_source(), formal=False).records,
        Receipt(event_id="c110-seed-event", task_id="c110-seed", shard_id="page-1", trace_id="c110-seed"),
    )
    assert result.created == 1 and result.output_ids == [int(OUTPUT)]
    with database.transaction() as sql:
        assert sql.execute("UPDATE out_output SET is_public=TRUE WHERE id=?", (int(OUTPUT),)).rowcount == 1


def synthetic_source() -> SourceSpec:
    return SourceSpec(source_id=SOURCE_ID, source_code="synthetic-paper", robots_allowed=True, license="CC0-1.0",
                      rate_limit=0.1, approved=True, synthetic=True, taxonomy_version="c110",
                      institution_aliases={}, field_mapping={"C110": "C110"}, field_keywords={})


def synthetic_record(row: dict, *, source_version: int, snapshot_key: str | None = None) -> dict:
    number = row["source_url"].rsplit("/", 1)[1]
    return {**row, "type": "paper", "external_id": number, "source_version": source_version,
            "year": 2026 if number == "1" else 2025, "fields": ["C110"], "snapshot_key": snapshot_key,
            "doi": DOI if number == "1" else "10.9999/c110-synthetic-private",
            "authors": [{"name": "验收学者", "order": 1, "orcid": "0000-0002-1825-0097"}]}


@pytest.fixture(scope="session")
def database() -> Database:
    assert_isolated()
    return Database.from_env()


@pytest.fixture(scope="session")
def broker(database):
    connection = pika.BlockingConnection(pika.ConnectionParameters(
        host="rabbitmq", virtual_host="c110",
        credentials=pika.PlainCredentials("c110", os.environ["ASP_ETL_MQ_PASSWORD"]),
        connection_attempts=5, retry_delay=1,
    ))
    channel = connection.channel()
    channel.exchange_declare("scholaris.events", exchange_type="topic", durable=True)
    channel.queue_declare(COMMANDS, durable=True)
    channel.queue_declare(RECEIPTS, durable=True)
    for routing in ("collection.task.requested", "collection.task.stop"):
        channel.queue_bind(COMMANDS, "scholaris.events", routing)
    for routing in ("collection.task.started", "collection.task.progress", "collection.task.failed",
                    "collection.task.finished", "collection.task.stop.ack", "collection.shard.reported"):
        channel.queue_bind(RECEIPTS, "scholaris.events", routing)
    channel.confirm_delivery()
    yield channel
    if connection.is_open:
        connection.close()


@pytest.fixture(scope="session")
def gateway(database, broker):
    seed_data(database)
    route = Gateway()

    def ready():
        try:
            with urlopen(GATEWAY + "/health/ready", timeout=2) as response:
                return response.status == 200
        except URLError:
            return False

    await_result("网关及其就绪依赖", ready, 60)
    record("fixture", project=os.environ["ASP_C110_PROJECT"], database="c110_acceptance")
    return route


@pytest.fixture(scope="session")
def index(database, gateway):
    es = Elasticsearch.from_env()
    assert es.active() is None, "请重置本次项目的 ES 数据卷"
    assert not es.request("GET", "/_resolve/index/asp_scholars*")["indices"]
    scholar_template = TEMPLATE.with_name("asp_scholars.template.json")
    es.request("PUT", "/_index_template/asp_scholars", json.loads(scholar_template.read_text(encoding="utf-8")))
    es.request("PUT", "/asp_scholars_v1", {})
    with sql_read(database) as sql:
        sql.execute("""SELECT s.id,s.display_name,EXISTS(
                    SELECT 1 FROM clm_portal_grant g WHERE g.scholar_id=s.id AND g.revoked_at IS NULL
                    ) AS claimed FROM sch_scholar s""")
        for scholar in sql.fetchall():
            es.request("PUT", f"/asp_scholars_v1/_doc/{scholar['id']}", {
                "scholar_id": str(scholar["id"]), "name": scholar["display_name"],
                "claim_status": "claimed" if scholar["claimed"] else "unclaimed",
            })
    es.request("POST", "/asp_scholars_v1/_refresh")
    index = OutputIndex(database, es)
    index.rebuild("asp_outputs_v1", TEMPLATE, 50)
    return index
