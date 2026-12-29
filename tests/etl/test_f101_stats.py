"""真实发布器与打包的统计服务共享数据卷，应用目录禁止写入 build。"""
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import time
from urllib.error import HTTPError, URLError
from urllib.request import build_opener, ProxyHandler

import pytest

from etl.merge.database import Database
from etl.stats_snapshot import publish


def test_reuse_identical_facts_without_hiding_changes_or_corruption(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    """水位未变也必须识别认领关系变化；重复刷新不覆盖上一版本。"""
    db = Database(tmp_path / "facts.db")
    db.initialize_fixture()
    volume = tmp_path / "publications"
    facts = {"claimedScholarIds": [], "dataAsOf": "2025-12-31T00:00:00Z", "metricVersion": "metric-v1"}
    times = iter(f"2026-12-29T00:0{i}:00Z" for i in range(6))
    monkeypatch.setattr("etl.stats_snapshot.collect", lambda *_: dict(facts, generatedAt=next(times)))

    def refresh() -> dict:
        publish(db, volume)
        return json.loads((volume / "manifest.json").read_bytes())

    first = refresh()
    assert refresh() == first
    facts["claimedScholarIds"] = [1]
    second = refresh()
    assert second["current"] != first["current"] and second["previous"] == first["current"]
    assert refresh() == second
    assert len(list(volume.glob("*.json"))) == 3
    file = volume / (second["current"] + ".json")
    file.write_bytes(file.read_bytes().replace(b"[1]", b"[2]"))
    repaired = refresh()
    assert repaired["current"] != second["current"]
    (volume / (repaired["current"] + ".json")).unlink()
    assert refresh()["current"] != repaired["current"]


@pytest.mark.skipif(os.getenv("ASP_F101_TEST") != "1", reason="需要已打包的 stats-service 和 JDK 25")
def test_published_analysis(tmp_path):
    target = Path(__file__).resolve().parents[2] / "services/stats-service/target"
    jar, = target.glob("stats-service-*.jar")
    (tmp_path / "build").write_text("应用目录不可用于持久化", encoding="utf8")
    volume = tmp_path / "data"
    db = Database(tmp_path / "facts.db")
    db.initialize_fixture()
    with db.transaction() as sql:
        sql.execute("CREATE TABLE clm_portal_grant(scholar_id INTEGER, revoked_at TEXT)")
        sql.execute("INSERT INTO sch_field(id,code,taxonomy_version) VALUES (1,'AI','v1')")
        for i in (1, 2):
            sql.execute("INSERT INTO sch_scholar VALUES (?, '样本', 'sample', NULL)", (i,))
        for i in range(1, 9):
            sql.execute("""INSERT INTO out_output(id,output_type,title,related_year,version,
                        is_simulated,is_public,deleted,updated_at)
                        VALUES (?,'paper','样本',?,1,1,1,0,'2025-01-01T00:00:00Z')""", (i, 2016+i))
            sql.execute("INSERT INTO out_output_field VALUES (?,1,'v1',1)", (i,))
            for author in (1, 2):
                sql.execute("""INSERT INTO out_output_author(id,output_id,scholar_id,author_order)
                               VALUES (?,?,?,?)""", (2*i+author, i, author, author))
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    env = {k:v for k,v in os.environ.items() if not k.startswith("ASP_")}
    env.update(ASP_STATS_PORT=str(port), ASP_STATS_BIND="127.0.0.1",
               ASP_AUTH_JWT_SECRET=secrets.token_hex(32), ASP_SERVICE_TOKEN=secrets.token_hex(32))
    opener = build_opener(ProxyHandler({}))
    origin = f"http://127.0.0.1:{port}"
    process = subprocess.Popen(["java", "-jar", str(jar)], cwd=tmp_path, env=env,
                               stdout=subprocess.DEVNULL)
    def get(route):
        try:
            response = opener.open(origin + "/api/v1/stats/" + route, timeout=10)
        except HTTPError as error:
            response = error
        with response:
            body = json.load(response)
            print(route.split("?")[0], response.status, body["code"], body.get("data", {}).get("state"))
            assert response.status == 200 and body["code"] == 0, body
            return body["data"]

    try:
        for _ in range(120):
            assert process.poll() is None
            try:
                with opener.open(origin + "/actuator/health", timeout=1):
                    break
            except URLError:
                time.sleep(.25)
        else:
            pytest.fail("统计服务启动超时")
        network = "network/1?field=AI"
        centrality = "network/1/centrality?field=AI"
        path = "network/1/path?targetScholarId=2&field=AI"
        forecast = "fields/AI/forecast"
        for route in (network, centrality, path):
            assert get(route)["state"] == "not_generated"
        assert get(forecast)["state"] == "insufficient_data"
        publish(db, volume / "publications", mock=True)
        result = get(network)
        assert result["state"] == "ready"
        snapshot = result["snapshot"]
        assert snapshot["result"]["edges"][0]["sharedOutputCount"] == 8
        sid = snapshot["meta"]["snapshotId"]
        assert get(centrality + "&snapshotId=" + sid)["degreeCentrality"] == 1
        assert get(path + "&snapshotId=" + sid)["scholarIds"] == ["1", "2"]
        assert get(forecast + "?snapshotId=" + sid)["state"] == "ready"
        assert get(forecast + "?yearFrom=2022")["state"] == "insufficient_data"
        assert get(network + "&yearFrom=2025")["snapshot"]["dataStatus"] == "no_data"
        assert (volume / "analysis-snapshots" / (sid + ".json")).is_file()
        assert list((volume / "forecast-evaluations").glob("*.json"))
        (volume / "publications/manifest.json").write_text("{}", encoding="utf8")
        for route in (network, centrality, path):
            assert get(route)["state"] == "refresh_failed"
    finally:
        process.terminate()
        process.wait(timeout=15)
