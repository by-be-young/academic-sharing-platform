"""真实 HTTP 入口。只记录路由、状态、响应时间和 traceId。"""
import json
import math
import statistics
from threading import Lock
import time
from concurrent.futures import ThreadPoolExecutor
from urllib.error import HTTPError
from urllib.request import Request, build_opener, ProxyHandler
from uuid import uuid4
from c211_fixture import sql, OUT

BASE = "http://127.0.0.1:18082"
LOG_LOCK = Lock()
LOG = OUT / "evidence.jsonl"


def call(path, body=None, auth=None, status=200, headers=None):
    trace = "b211-" + uuid4().hex
    h = {"X-Trace-Id": trace, "Origin": BASE}
    if auth:
        h["Authorization"] = "Bearer " + auth["accessToken"]
    if body is not None:
        h["Idempotency-Key"] = uuid4().hex
        if not isinstance(body, bytes):
            body = json.dumps(body).encode()
            h["Content-Type"] = "application/json"
    h.update(headers or {})
    req = Request(BASE + "/api/v1/" + path, data=body, headers=h)
    opener = build_opener(ProxyHandler({}))
    start = time.perf_counter()
    try:
        reply = opener.open(req, timeout=20)
    except HTTPError as error:
        reply = error
    with reply:
        raw = reply.read()
        ms = round((time.perf_counter() - start) * 1000, 2)
        with LOG_LOCK, LOG.open("a", encoding="utf8") as stream:
            print(json.dumps(dict(path=path, trace=trace, status=reply.status, ms=ms)), file=stream)
        assert reply.status == status, (path, reply.status, trace)
        envelope = json.loads(raw)
        assert envelope["traceId"] == trace == reply.headers["X-Trace-Id"]
        if status >= 400:
            assert envelope["code"] // 100 == status
            return None, ms, trace
        assert envelope["code"] == 0
        data = envelope["data"]
        if path in ("auth/login", "auth/refresh"):
            data["cookie"] = reply.headers["Set-Cookie"].split(";", 1)[0]
        return data, ms, trace


def performance():
    for path in ("search/outputs?type=paper", "search/outputs?type=paper&facets=year",
                 "stats/overview?field=SYN-F01"):
        def sample(_):
            data, ms, _ = call(path)
            if path.startswith("stats"):
                assert data["state"] == "ready" and data["snapshot"]["meta"]["isMock"]
                assert data["snapshot"]["result"]["effectiveOutputs"] > 0
            else:
                assert data["total"] == 2609 and data["items"]
                if "facets" in path:
                    assert data["facets"]
            return ms
        sample(0)
        with ThreadPoolExecutor(max_workers=4) as pool:
            times = sorted(pool.map(sample, range(40)))
        print(path, "n=40 concurrency=4 median_ms=", statistics.median(times),
              "p95_ms=", times[math.ceil(len(times)*.95)-1], flush=True)


def claim(owner, reviewer, scholar, output):
    portal = call("scholars/" + scholar)[0]
    assert portal["scholar"]["id"] == scholar
    assert call("outputs/" + output)[0]["summary"]["id"] == output
    submitted = call("claims", dict(scholarId=scholar, selectedOutputIds=[output], evidenceIds=[],
                     previousApplicationId=None, applicantName="合成申请人", institution=None,
                     contactEmail="sample@example.invalid", statement="C211 合成申请"), owner, 201)[0]
    assert submitted["status"] == "pending_conditions"
    boundary = uuid4().hex
    pdf = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="sample.pdf"\r\n'
           f'Content-Type: application/pdf\r\n\r\n%PDF-1.7\n% SYNTHETIC\n\r\n--{boundary}--\r\n').encode()
    evidence = call("claim-evidence", pdf, owner, 201,
                    {"Content-Type": "multipart/form-data; boundary=" + boundary})[0]
    cid = submitted["id"]
    ready = call(f"claims/{cid}/evidence", dict(version=submitted["version"], evidenceIds=[evidence["id"]]), owner)[0]
    assert ready["status"] == "pending_review"
    approved = call(f"admin/claims/{cid}/review", dict(decision="approve", reason="合成材料核验",
                    version=ready["version"], checkClear=True, checkValid=True, checkConsistent=True), reviewer)[0]
    assert approved["status"] == "approved"
    assert call("auth/me", auth=owner)[0]["scholarId"] == scholar
    assert call("scholars/" + scholar)[0]["scholar"]["claimState"] == "claimed"
    timeline = call(f"scholars/{scholar}/timeline")[0]
    assert timeline["total"] > 0 and timeline["items"]
    missing = call(f"scholars/{scholar}/completeness", auth=owner)[0]
    assert isinstance(missing["missingItems"], list)
    print("claim approved, portal claimed", "timeline", timeline["total"], "missing", len(missing["missingItems"]))


def govern(reviewer, target, version):
    path = "admin/governance/21105/"
    query = f"SELECT version,title FROM out_output WHERE id={target}"
    before = sql(query)
    preview = call(path + "preview", dict(version=1, action="correct", reason="核对合成标题"), reviewer)[0]
    assert before == sql(query) and preview["affectedOutputs"] == 1
    result, _, trace = call(path + "execute", dict(version=1, previewId=preview["previewId"]), reviewer)
    assert sql(query) == f"{version+1}\tSYNTHETIC C211 verified title"
    assert result["affectedIds"] == preview["affectedIds"]
    print("governance readback ok", trace)
    audit = call("admin/audit?page=1&size=1&traceId=" + trace, auth=reviewer)[0]
    assert audit["total"] == 1
    item = audit["items"][0]
    assert item["id"] == result["auditId"] and item["detail"] == "difference=0"
    assert item["beforeValue"]["version"] == version and item["afterValue"]["version"] == version+1
    print("audit difference=0", item["id"])


def check(credentials, output, scholar, target, version):
    owner, reviewer = [call("auth/login", dict(username=k, password=v))[0] for k, v in credentials.items()]
    assert call("auth/me", auth=owner)[0]["accountId"] == "21101"
    owner = call("auth/refresh", {}, headers={"Cookie": owner["cookie"], "X-CSRF-Token": owner["csrfToken"]})[0]
    assert call("auth/me", auth=owner)[0]["accountId"] == "21101"
    print("auth login + refresh + identity OK", flush=True)
    failures = []
    for name, fn in [("performance", performance), ("claim", lambda: claim(owner, reviewer, scholar, output)),
                     ("governance", lambda: govern(reviewer, target, version))]:
        try:
            fn()
        except Exception as exc:
            failures.append((name, type(exc).__name__, exc.args if isinstance(exc, AssertionError) else ""))
    for session in (owner, reviewer):
        assert call("auth/logout", {}, session, headers={"Cookie": session["cookie"],
                    "X-CSRF-Token": session["csrfToken"]})[0]["revoked"]
    if failures:
        raise AssertionError(failures)
