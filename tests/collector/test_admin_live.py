"""隔离实进程：HTTP 创建 → admin Outbox 文件 → Python 执行 → 回执 → HTTP 查询。

认证依赖使用明确的契约替身；消息通道为离线 spool，不报告生产 MQ 或 JWT 联通。
"""
import json
import os
from pathlib import Path
import socket
import subprocess
import re
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import HTTPError
from urllib.request import Request, urlopen

import pytest

from collector.admin_adapter import AdminCommandAdapter
from collector.models import Event, ShardReceipt
from collector.scheduler.engine import Engine
from collector.sources import load_registry
from commons.config import Settings

ROOT = Path(__file__).resolve().parents[2]
pytestmark = pytest.mark.skipif(os.environ.get("ASP_ADMIN_LIVE") != "1", reason="显式开启 Java/Python 隔离实进程验证")


def until(check, seconds=25):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            result = check()
            if result:
                return result
        except (OSError, ValueError, KeyError):
            pass
        time.sleep(0.1)
    raise AssertionError("隔离链路未在时限内满足条件")


def test_http_collector_six_states_and_governance(tmp_path):
    class Identity(BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"code": 0, "message": "ok", "traceId": "synthetic-auth", "data": {
                "accountId": "synthetic-admin", "username": "synthetic", "scholarId": None,
                "permissions": ["collection:manage", "data:govern"]}}).encode())

        def log_message(self, *_args):
            pass

    identity = ThreadingHTTPServer(("127.0.0.1", 0), Identity)
    thread = threading.Thread(target=identity.serve_forever, daemon=True)
    thread.start()
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    registry = load_registry(ROOT / "data-plane/config/synthetic-sources.json")
    source = registry.sources[0]
    fixture = {"sources": {source.source_id: {"value": {"id": source.source_id, "name": source.source_name,
               "robotsAllowed": True, "license": source.license, "rateLimit": 0.1, "configVersion": source.config_version,
               "status": "active", "permissionStatus": "approved"}, "sourceCode": "synthetic", "actors": ["synthetic-admin"]}},
               "items": {"synthetic-gov": {"value": {"id": "synthetic-gov", "kind": "duplicate", "status": "pending",
                         "objectId": "synthetic-output", "version": 1, "evidence": {"kind": "snapshot", "referenceId": "synthetic-snapshot", "summary": "合成依据"}},
                         "actors": ["synthetic-admin"], "createdAt": "2026-12-07T00:00:00Z"}}}
    fixture_path = tmp_path / "seed.json"
    fixture_path.write_text(json.dumps(fixture), encoding="utf-8")
    commands, receipt_path = tmp_path / "commands.jsonl", tmp_path / "receipts.jsonl"
    env = dict(os.environ, ASP_ADMIN_STATE=str(tmp_path / "admin.json"), ASP_ADMIN_FIXTURE=str(fixture_path),
               ASP_ADMIN_TRANSPORT="spool", ASP_ADMIN_COMMANDS_FILE=str(commands), ASP_ADMIN_RECEIPTS_FILE=str(receipt_path),
               ASP_ADMIN_ISOLATED_GOVERNANCE="true", ASP_ADMIN_POLL_MS="100", ASP_SERVER_PORT=str(port),
               ASP_AUTH_BASE_URL=f"http://127.0.0.1:{identity.server_port}")
    jar = ROOT / "services/admin-service/target/admin-service-0.1.0-SNAPSHOT.jar"
    assert jar.exists(), "先运行 admin-service Maven verify"
    log = (tmp_path / "admin-process.log").open("w", encoding="utf-8")
    # Windows javapath 可能只结束启动器；直接启动实际 JDK，确保结束测试时关闭持锁 JVM。
    properties = subprocess.run(["java", "-XshowSettings:properties", "-version"], capture_output=True, text=True, check=True)
    java_home = re.search(r"^\s*java.home\s*=\s*(.+)$", properties.stderr, re.MULTILINE)
    assert java_home is not None
    java = Path(java_home.group(1).strip()) / "bin" / ("java.exe" if os.name == "nt" else "java")
    process = subprocess.Popen([str(java), "-jar", str(jar)], cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    base = f"http://127.0.0.1:{port}"

    def http(path, body=None, key=None):
        headers = {"Authorization": "Bearer synthetic-contract-fixture", "Content-Type": "application/json", "X-Trace-Id": "synthetic-live"}
        if key:
            headers["Idempotency-Key"] = key
        request = Request(base + path, None if body is None else json.dumps(body).encode(), headers)
        with urlopen(request, timeout=3) as response:
            return json.load(response)["data"]

    now = [1796608800.0]
    engine = Engine(Settings(db_path=tmp_path / "collector.db"), clock=lambda: now[0], jitter=lambda: 0)
    adapter = AdminCommandAdapter(engine, registry)

    def consume():
        lines = until(lambda: commands.read_text(encoding="utf-8").splitlines() if commands.exists() else None)
        for line in lines:
            adapter.accept(json.loads(line))

    def export():
        # 原子替换，避免 Java 读到 JSONL 半行。
        temporary = tmp_path / "receipts-new.jsonl"
        engine.export(temporary)
        temporary.replace(receipt_path)

    states = {"PENDING"}

    def wait_state(task_id, expected):
        def check():
            task = http(f"/api/v1/admin/collection/tasks/{task_id}")
            return task if task["status"] == expected else None
        result = until(check)
        states.add(result["status"])
        return result

    try:
        until(lambda: urlopen(base + "/health/live", timeout=1).status == 200)
        task = http("/api/v1/admin/collection/tasks", {"sourceId": source.source_id, "mode": "full", "windowStart": None, "windowEnd": None}, "create")
        consume()
        task_id = task["id"]
        engine.start(task_id); export(); wait_state(task_id, "RUNNING")
        delay = engine.fail(task_id, "page-1", "TEMP", retryable=True)
        export(); wait_state(task_id, "RETRYING")
        now[0] += delay
        engine.start(task_id)
        engine.fail(task_id, "page-1", "PERMANENT", retryable=False)
        export(); failed = wait_state(task_id, "FAILED")
        http(f"/api/v1/admin/collection/tasks/{task_id}/actions", {"action": "reopen", "version": failed["version"], "reason": "合成重开"}, "reopen")
        until(lambda: commands.read_text().count("collection.task.requested") == 2)
        consume()
        engine.start(task_id); export(); running = wait_state(task_id, "RUNNING")
        assert running["attempt"] == 2
        http(f"/api/v1/admin/collection/tasks/{task_id}/actions", {"action": "stop", "version": running["version"], "reason": "合成停止"}, "stop")
        until(lambda: "collection.task.stop" in commands.read_text())
        consume(); engine.acknowledge_stop(task_id); export()
        assert wait_state(task_id, "STOPPED")["operation"]["state"] == "completed"

        second = http("/api/v1/admin/collection/tasks", {"sourceId": source.source_id, "mode": "full", "windowStart": None, "windowEnd": None}, "second")
        until(lambda: commands.read_text().count("collection.task.requested") == 3)
        consume(); second_id = second["id"]
        engine.start(second_id)
        for i in range(2):
            shard = engine.claim(second_id)
            receipt = ShardReceipt(taskId=second_id, attempt=1, shardId=shard.shard_id, reportedAt=engine.now(), status="SUCCESS", fetched=1, failed=1 if i == 0 else 0, checkpoint=None)
            engine.report(Event(eventId=f"synthetic-shard-{i}", eventType="collection.shard.reported", occurredAt=engine.now(), traceId="synthetic-live", payload=receipt.model_dump(mode="json")), f"synthetic/snapshot-{i}.json")
        engine.finish(second_id); export()
        done = wait_state(second_id, "SUCCESS")
        assert done["resultStatus"] == "partial_success"
        assert done["downstream"] == {"indexState": "pending", "statsState": "pending"}
        assert states == {"PENDING", "RUNNING", "RETRYING", "FAILED", "STOPPED", "SUCCESS"}

        p = http("/api/v1/admin/governance/synthetic-gov/preview", {"version": 1, "action": "correct", "reason": "合成治理"})
        result = http("/api/v1/admin/governance/synthetic-gov/execute", {"previewId": p["previewId"], "version": 1}, "execute")
        assert result == http("/api/v1/admin/governance/synthetic-gov/execute", {"previewId": p["previewId"], "version": 1}, "execute")
        with pytest.raises(HTTPError) as error:
            http("/api/v1/admin/governance/synthetic-gov/execute", {"previewId": p["previewId"], "version": 1}, "another")
        assert error.value.code == 409
        audit = http("/api/v1/admin/audit?objectId=synthetic-gov&result=success")
        assert any(row["id"] == result["auditId"] and row["beforeValue"] and row["afterValue"] for row in audit["items"])
    finally:
        process.terminate()
        try:
            process.wait(timeout=10)
        except subprocess.TimeoutExpired:
            process.kill(); process.wait(timeout=5)
        identity.shutdown(); identity.server_close(); log.close()
