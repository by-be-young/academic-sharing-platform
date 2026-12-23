"""复核归档证据。只读取文件，不启动或修改服务。"""
import csv
import json
import re
import statistics
from collections import Counter
from pathlib import Path

DOCS = Path(__file__).resolve().parents[2] / "docs"
TEST = DOCS / "06-测试"
DIR = TEST / "证据/2026-12-20-C2-11"


def read(path):
    return path.read_text(encoding="utf-8-sig")


def rows(name):
    with (DIR / name).open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def requirements(path):
    return Counter(re.findall(r"^\| (SRS-[A-Z]+-\d{3}) \|", read(path), re.M))


def main():
    if not __debug__:
        raise RuntimeError("请启用断言")
    log = read(DIR / "执行-01.txt")
    matrix = TEST / "C2-11需求与创新验收证据矩阵.md"
    ids = requirements(matrix)
    assert len(ids) == sum(ids.values()) == 77
    assert ids == requirements(DOCS / "05-构件设计/需求追溯矩阵.md")
    assert ids == requirements(next(DOCS.rglob("*-SRS.md")))
    for i in range(1, 10):
        assert re.search(rf"^\| SRS-OPT-{i:03} \|.*\| AC-{i} ", read(matrix), re.M)
    print("C2-11 | B | 94f1667d | 本地合成数据归档复核")
    phases = [json.loads(s) for s in log.splitlines() if s.startswith('{"phase"')]
    assert [p["phase"] for p in phases] == ["base", "incremental", "refetch"]
    for p, n in zip(phases, [2600, 2609, 2609]):
        assert p["counts"] == dict.fromkeys(["paper", "project", "award", "patent"], n)
    health = json.loads(next(s for s in log.splitlines() if s.startswith('["admin healthy"')))
    assert len(set(health)) == 13 and all(s.endswith(" healthy") for s in health)
    print("PASS  Compose 13/13 | 采集、清洗入库 10400 -> 10436 -> 10436")
    api, perf = rows("网关-01.csv"), rows("性能-02.csv")
    assert len(api) == 20 and len(perf) == 123
    assert len({r["trace"] for r in api + perf if re.fullmatch(r"b211-[a-f0-9]{32}", r["trace"])}) == 143
    for r in api + perf:
        assert r["status"] == ("201" if r["path"] in ("claims", "claim-evidence") else "200")
    paths = [r["path"] for r in api]
    assert paths.count("auth/logout") == paths.count("auth/login") == 2
    assert "auth/refresh" in paths and "auth login + refresh + identity OK" in log
    assert "claims" in paths and any(p.endswith("/review") for p in paths)
    print("PASS  认证 登录 / 刷新 / 身份 / 双账号退出")
    claim = re.search(r"claim approved, portal claimed timeline (\d+) missing (\d+)", log)
    assert claim and int(claim[1]) > 0
    print(f"PASS  认领 approved | 门户 claimed | 时间轴 {claim[1]} | 提示 {claim[2]}")
    trace = next(r["trace"] for r in api if r["path"].endswith("/execute"))
    assert any(p.endswith("/preview") for p in paths) and any(p.endswith("traceId=" + trace) for p in paths)
    assert "governance readback ok " + trace in log and "audit difference=0" in log
    print("PASS  管理治理写回、审计 difference=0 | HTTP 20/20")
    for name, path in zip(["成果检索", "年份分面", "统计总览"], [
            "search/outputs?type=paper", "search/outputs?type=paper&facets=year", "stats/overview?field=SYN-F01"]):
        times = sorted([float(r["ms"]) for r in perf if r["path"] == path][1:])
        assert len(times) == 40 and min(times) > 0
        assert f"p95_ms= {times[37]}" in log.split("[perf.log]")[1]
        print(f"PASS  {name} 40/40 HTTP 200 | median {statistics.median(times):.2f} ms | P95 {times[37]} ms")
    counts = re.findall(r"Tests run: (\d+), Failures: 0, Errors: 0, Skipped: (\d+)$", log, re.M)
    assert len(counts) == 9 and counts[-1] == ("1", "0") and log.count("BUILD SUCCESS") == 2
    assert sum(int(n) for n, _ in counts[:-1]) == 120 and sum(int(s) for _, s in counts) == 1
    assert all(s in log for s in ["184 passed, 6 skipped", "1 failed, 4 passed", "48 passed (48)", "built in"])
    assert log.count("1 passed in") == 2 and re.search(r"TOTAL\s+4433\s+614\s+86%", log)
    print("PASS  Maven BUILD SUCCESS 119+补测1 | pytest 184+补测6 (86%) | Web 48")
    print("归档  SRS 77/77 | 创新 9/9 已核对 | 存在阻塞，详见矩阵")


if __name__ == "__main__":
    main()
