"""A 组万条合成事实经发布卷和隔离 ES 到两个打包服务的 HTTP 基线。"""
from concurrent.futures import ThreadPoolExecutor
import json
import os
from pathlib import Path
import sqlite3
import secrets
import socket
import subprocess
from statistics import median
from time import perf_counter
from typing import Callable, Iterator
from urllib.request import Request, urlopen

import pytest

from e2e.test_c2_01_stats import server
from etl.incremental.pipeline import run
from etl.index.__main__ import TEMPLATE
from etl.index.elasticsearch import Elasticsearch
from etl.merge.database import Database
from etl.stats_snapshot import publish
from test_output_search_live import live_es, search_origin, eventually

pytestmark = pytest.mark.skipif(os.getenv("ASP_C210_TEST") != "1", reason="需要独立空 ES 和两个服务 JAR")


def bulk(es: Elasticsearch, index: str, items: Iterator[tuple[str, dict]]) -> None:
    """向新建物理索引批量写入，逐批检查 ES 部分失败。"""
    lines = []
    for key, doc in items:
        lines.extend([json.dumps({"create": {"_id": key}}), json.dumps(doc, ensure_ascii=False)])
        if len(lines) == 1000:
            send(es, index, lines)
            lines.clear()
    if lines:
        send(es, index, lines)
    es.request("POST", f"/{index}/_refresh")


def send(es: Elasticsearch, index: str, lines: list[str]) -> None:
    """Bulk 请求以换行符结束，每份文档占两行。"""
    request = Request(f"{es.endpoint}/{index}/_bulk", ("\n".join(lines) + "\n").encode(),
                      {"Content-Type": "application/x-ndjson"})
    with urlopen(request, timeout=60) as reply:
        assert not json.load(reply)["errors"]


def measure(name: str, operation: Callable[[], None]) -> None:
    """先预热，再测串行 20 次和四线程 20 次，P95 取升序第 19 个。"""
    def once(_: int) -> float:
        start = perf_counter()
        operation()
        return (perf_counter() - start) * 1000

    operation()
    for workers in (1, 4):
        with ThreadPoolExecutor(workers) as pool:
            times = sorted(pool.map(once, range(20)))
        print(f"{name} workers={workers} n=20 median={median(times):.2f}ms p95={times[18]:.2f}ms")


@pytest.fixture
def gateway(tmp_path: Path, search_origin: str, server: str) -> Iterator[str]:
    """两个公开查询经当前网关转发，绑定回环，使用一次性测试配置。"""
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    jar, = Path("services/gateway/target").glob("gateway-*.jar")
    env = dict(os.environ, ASP_GATEWAY_PORT=str(port), ASP_GATEWAY_BIND="127.0.0.1",
               ASP_STATS_URL=server, ASP_SEARCH_URL=search_origin, ASP_SERVICE_TOKEN=secrets.token_hex(32),
               ASP_AUTH_JWT_SECRET=secrets.token_hex(32))
    origin = f"http://127.0.0.1:{port}"
    with (tmp_path / "gateway.log").open("wb") as log:
        process = subprocess.Popen(["java", "-jar", str(jar)], env=env, stdout=log, stderr=subprocess.STDOUT)
        try:
            eventually(lambda: urlopen(origin + "/health/live", timeout=2).status == 200)
            yield origin
        finally:
            process.terminate()
            process.wait(timeout=10)


def test_bulk_to_http(tmp_path: Path, live_es: Elasticsearch, gateway: str) -> None:
    """使用同一次采集的投影、学者和统计事实，独立校验两个服务的返回数量。"""
    root = Path(os.getenv("ASP_C210_ROOT", str(tmp_path))) / "synthetic-bulk"
    result = run(root)
    assert result["total"] == result["simulated"] == 10000
    assert result["phases"]["repeat"]["created"] == result["pendingOutbox"] == 0
    assert result["phases"]["incremental"]["updated"] == 4
    assert live_es.endpoint.startswith("http://127.0.0.1:")
    # C2-03 离线库不含门户授权表。在临时副本补 C2-01 的空授权夹具，保留原库。
    facts = tmp_path / "sample.db"
    with sqlite3.connect(root / "synthetic-facts.sqlite3") as source, sqlite3.connect(facts) as target:
        source.backup(target)
        target.execute("CREATE TABLE clm_portal_grant(scholar_id INTEGER, revoked_at TEXT)")
    publish(Database(facts), tmp_path, mock=True)
    live_es.create("asp_outputs_v1", TEMPLATE)
    with sqlite3.connect(root / "synthetic-index.sqlite3") as db:
        bulk(live_es, "asp_outputs_v1", ((k, json.loads(v)) for k, v in db.execute("SELECT id,body FROM documents")))
    live_es.verify_count("asp_outputs_v1", 10000)
    live_es.route(None, "asp_outputs_v1")
    template = TEMPLATE.with_name("asp_scholars.template.json")
    live_es.request("PUT", "/_index_template/asp_scholars", json.loads(template.read_text(encoding="utf8")))
    live_es.request("PUT", "/asp_scholars_v1", {})
    with sqlite3.connect(facts) as db:
        assert db.execute("SELECT COUNT(*) FROM clm_portal_grant").fetchone()[0] == 0
        bulk(live_es, "asp_scholars_v1", ((str(k), {"scholar_id": str(k), "claim_status": "unclaimed"})
                                          for k, in db.execute("SELECT id FROM sch_scholar")))

    def search() -> None:
        with urlopen(gateway + "/api/v1/search/outputs?type=paper&size=20", timeout=15) as reply:
            page = json.load(reply)["data"]
        assert page["total"] == 2500 and len(page["items"]) == 20

    def overview() -> None:
        with urlopen(gateway + "/api/v1/stats/overview?field=SYNTHETIC", timeout=30) as reply:
            snapshot = json.load(reply)["data"]["snapshot"]
        assert snapshot["meta"]["isMock"] and snapshot["result"]["effectiveOutputs"] == 10000

    measure("search", search)
    measure("overview", overview)
