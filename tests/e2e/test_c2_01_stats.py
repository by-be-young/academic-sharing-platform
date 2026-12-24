"""C2-01 隔离事实库 → 发布卷 → 打包服务 → 冻结 OpenAPI。"""
import json
import os
from pathlib import Path
import secrets
import socket
import sqlite3
import subprocess
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

import pytest
import yaml
from jsonschema import Draft202012Validator
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

from etl.merge.database import Database
from etl.stats_snapshot import publish

ROOT = Path(__file__).resolve().parents[2]
TARGET = ROOT / "services/stats-service/target"
pytestmark = pytest.mark.skipif(os.getenv("ASP_C201_TEST") != "1", reason="需要 JDK 25 和打包的统计服务")


@pytest.fixture
def server(tmp_path: Path):
    """仅监听回环地址，测试进程使用临时凭据和独立快照卷。"""
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    env = dict(os.environ, ASP_AUTH_JWT_SECRET=secrets.token_hex(32), ASP_SERVICE_TOKEN=secrets.token_hex(32),
               ASP_STATS_DIRECTORY=str(tmp_path), ASP_STATS_PORT=str(port), ASP_STATS_BIND="127.0.0.1")
    java = Path(env["JAVA_HOME"]) / "bin/java"
    jar, = TARGET.glob("stats-service-*.jar")
    process = subprocess.Popen([str(java), "-jar", str(jar)], env=env)
    origin = f"http://127.0.0.1:{port}"
    try:
        for _ in range(120):
            assert process.poll() is None
            try:
                with urlopen(origin + "/actuator/health", timeout=1):
                    break
            except URLError:
                time.sleep(0.25)
        yield origin
    finally:
        process.terminate()
        process.wait(timeout=10)


def test_snapshot_lifecycle(server: str, tmp_path: Path) -> None:
    """覆盖未生成、跨页并列、历史重读、损坏回退及参数错误。"""
    registry = Registry()
    base = "https://contracts.invalid/"
    for file in ("stats.openapi.yaml", "common.openapi.yaml"):
        spec = yaml.safe_load((ROOT / "contracts/openapi" / file).read_text(encoding="utf8"))
        registry = registry.with_resource(base + file, Resource(spec, DRAFT202012))

    def get(route: str, query: str = "field=AI", status: int = 200) -> dict:
        path = "/api/v1/stats/" + route
        try:
            response = urlopen(Request(server + path + "?" + query, headers={"X-Trace-Id": "c201"}), timeout=8)
        except HTTPError as error:
            response = error
        with response:
            body = json.load(response)
            assert response.status == status, body
            ref = base + "stats.openapi.yaml#/paths/" + path.replace("/", "~1")
            ref += f"/get/responses/{status}/content/application~1json/schema"
            if status == 200:
                Draft202012Validator({"$ref": ref}, registry=registry).validate(body)
            else:
                assert body["code"] == 40001
            return body

    db = Database(tmp_path / "facts.db")
    db.initialize_fixture()
    with db.transaction() as sql:
        # 本地 merge 夹具只含成果表，单独模拟认领域的只读输入。
        sql.execute("CREATE TABLE clm_portal_grant(scholar_id INTEGER, revoked_at TEXT)")
        sql.execute("INSERT INTO sch_field(id,code,taxonomy_version) VALUES (1,'AI','v1')")
        for i in (1, 2, 3):
            sql.execute("INSERT INTO sch_scholar VALUES (?, '样本', 'sample', NULL)", (i,))
            sql.execute("INSERT INTO sch_institution VALUES (?, ?, 'sample')", (i, f"样本机构{i}"))
        for i, (year, public, updated) in enumerate((
                (2020, 1, "2024-01-01T00:00:01Z"),
                (2022, 1, "2024-01-02T03:04:05Z"),
                (None, 1, "2024-01-01T00:00:00Z"),
                (2023, 1, "2024-01-05T00:00:00Z"),
                (2024, 1, "2024-01-06T00:00:00Z"),
                (2024, 0, "2025-01-01T00:00:00Z"),
        ), 1):
            sql.execute("""INSERT INTO out_output(id,output_type,title,related_year,version,is_simulated,is_public,deleted,merged_into,updated_at)
                           VALUES (?,'paper','样本',?,1,1,?,?,?,?)""",
                        (i, year, public, int(i == 4), 1 if i == 5 else None, updated))
            sql.execute("INSERT INTO out_output_field VALUES (?,1,'v1',1)", (i,))
        for i, (output, scholar, institution) in enumerate(((1,1,1),(1,2,1),(2,3,2)), 1):
            sql.execute("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES (?,?,?,?)",
                        (i,output,scholar,i))
            sql.execute("INSERT INTO out_output_author_institution VALUES (?,?)", (i,institution))
        sql.execute("INSERT INTO out_output_author_institution VALUES (1,2),(3,1),(3,3)")

    routes = ("overview", "rankings", "trends")
    for route in routes:
        assert get(route)["data"] == {"state": "not_generated", "snapshot": None}
    with pytest.raises(sqlite3.OperationalError):
        publish(Database(tmp_path / "empty.db"), tmp_path, True)
    for route in routes:
        assert get(route)["data"] == {"state": "refresh_failed", "snapshot": None}
    publish(db, tmp_path, True)
    samples = {route: get(route) for route in routes}
    overview, ranks, trends = [value["data"]["snapshot"] for value in samples.values()]
    assert ranks["meta"] == overview["meta"] == trends["meta"]
    assert overview["meta"]["isMock"] is True
    assert overview["meta"]["dataAsOf"] == "2024-01-02T03:04:05Z"
    assert overview["result"]["effectiveOutputs"] == 3
    assert overview["result"]["unknownYearOutputs"] == overview["result"]["unknownInstitutionOutputs"] == 1
    assert [r["rank"] for r in ranks["result"]] == [1, 1, 3]
    assert [r["outputCount"] for r in ranks["result"]] == [2, 2, 1]
    assert ranks["size"] == 20
    assert get("overview", "field=BIO")["data"]["snapshot"]["dataStatus"] == "no_data"
    get("overview", "field=AI&yearFrom=2025&yearTo=2020", 400)
    get("rankings", "field=AI&snapshotId=" + "a" * 64, 400)
    assert trends["result"][1]["yearOnYear"] is None
    assert get("overview", "field=AI&yearFrom=2022&yearTo=2022")["data"]["snapshot"]["result"]["effectiveOutputs"] == 1
    assert get("rankings", "field=AI&size=101")["data"]["snapshot"]["size"] == 100
    first = get("rankings", "field=AI&size=1")["data"]["snapshot"]
    key = first["meta"]["snapshotId"]
    for query in ("page=2", "page=0", "size=0", "type=other", "snapshotId=missing",
                  f"page=2&snapshotId={key}", f"size=1&type=paper&snapshotId={key}"):
        get("rankings", "field=AI&" + query, 400)
    with db.transaction() as sql:
        sql.execute("INSERT INTO clm_portal_grant VALUES (1,NULL)")
    publish(db, tmp_path, True)
    second = get("rankings", f"field=AI&size=1&page=2&snapshotId={key}")["data"]["snapshot"]
    assert second["meta"] == first["meta"]
    assert second["result"] == ranks["result"][1:2]
    assert get("rankings")["data"]["snapshot"]["result"][0]["claimedOutputCount"] == 1
    manifest = tmp_path / "manifest.json"
    latest = json.loads(manifest.read_bytes())
    (tmp_path / (latest["current"] + ".json")).write_bytes(b"broken")
    for route in routes:
        data = get(route)["data"]
        assert data["state"] == "refresh_failed"
        assert data["snapshot"] == samples[route]["data"]["snapshot"]
    manifest.write_text(json.dumps(dict(latest, current=None, state="refreshing")))
    assert get("overview")["data"] == {"state": "refreshing", "snapshot": None}
    (TARGET / "c2-01.json").write_text(json.dumps(samples, ensure_ascii=False, indent=2) + "\n", encoding="utf8")
