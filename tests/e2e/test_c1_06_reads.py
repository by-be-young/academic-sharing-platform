"""使用隔离 MySQL、ES 和打包的 Java API 验证门户到四类成果的只读路径。"""
import json
import os
from datetime import datetime
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import quote, urlsplit
from urllib.request import Request, urlopen

import pytest
import yaml
from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

ROOT = Path(__file__).resolve().parents[2]
ENV = ("ASP_C106_TEST_GATEWAY", "ASP_C106_TEST_SCHOLAR", "ASP_C106_TEST_ES", "ASP_C106_TEST_AUTH_KEY")
pytestmark = pytest.mark.skipif(any(not os.environ.get(key) for key in ENV), reason="需要 C1-06 独立联调环境")


def get(origin, resource, status=200, extra=None):
    """检查状态码、响应信封和一致的追踪 ID。"""
    request = Request(origin + "/api/v1/" + resource, headers={"X-Trace-Id": "c106-fixture", **(extra or {})})
    try:
        response = urlopen(request, timeout=12)
    except HTTPError as error:
        response = error
    with response:
        assert response.code == status, (request.full_url, response.code, response.read().decode())
        envelope = json.load(response)
        assert envelope["traceId"] == response.headers["X-Trace-Id"] == "c106-fixture"
        if status == 200:
            assert envelope["code"] == 0
            return envelope["data"], response.headers
        assert envelope["code"] == status * 100 + 1
        assert "data" not in envelope
        return envelope, response.headers


@pytest.fixture(scope="module")
def contracts():
    """对冻结 YAML 的实际 Schema 进行 2020-12 校验，包含跨文件公共类型。"""
    origin = "https://contracts.invalid/"
    registry = Registry()
    for domain in ("scholar", "output", "common"):
        file = f"{domain}.openapi.yaml"
        contents = yaml.safe_load((ROOT / "contracts/openapi" / file).read_text(encoding="utf-8"))
        registry = registry.with_resource(origin + file, Resource(contents, DRAFT202012))
    formats = FormatChecker()

    @formats.checks("date-time", raises=ValueError)
    def timestamp(value):
        return not isinstance(value, str) or ("T" in value and datetime.fromisoformat(value).utcoffset() is not None)

    @formats.checks("uri", raises=ValueError)
    def uri(value):
        return not isinstance(value, str) or (bool(urlsplit(value).scheme) and not any(char.isspace() for char in value))

    return {
        name: Draft202012Validator({"$ref": f"{origin}{domain}.openapi.yaml#/components/schemas/{name}"},
                                   registry=registry, format_checker=formats)
        for domain, names in {
            "scholar": ("ScholarPortal", "OutputPage", "TimelinePage", "PortalCompleteness"),
            "output": ("OutputDetail", "RelatedOutputs", "SourceCompleteness", "OutputSupplement"),
        }.items()
        for name in names
    }


def test_portal_panels_page_and_permissions(contracts):
    gateway = os.environ["ASP_C106_TEST_GATEWAY"]
    scholar = os.environ["ASP_C106_TEST_SCHOLAR"]
    service_key = os.environ["ASP_C106_TEST_AUTH_KEY"]
    owner = {"X-User-Id": "7", "X-User-Service-Key": service_key}
    other = {**owner, "X-User-Id": "8", "X-User-Permissions": "claim:review,data:govern"}

    portal, _ = get(gateway, "scholars/1")
    contracts["ScholarPortal"].validate(portal)
    assert portal["scholar"]["claimState"] == "claimed"
    assert portal["scholar"]["institutionNames"] == ["示例大学", "示例研究所"]
    assert portal["version"] == 1796518800000001
    assert portal["researchFields"] == ["0812"]
    assert portal["outputCounts"] == {"paper": 1, "patent": 1, "project": 1, "award": 1}
    assert all(status["state"] == "ready" for status in portal["panelStatus"].values())
    assert portal["panelStatus"]["researchFields"]["dataAsOf"] == "2026-12-06T01:00:00.000001Z"
    assert portal["panelStatus"]["outputCounts"]["dataAsOf"] == "2026-12-06T03:00:00Z"
    empty, _ = get(gateway, "scholars/4")
    assert sum(empty["outputCounts"].values()) == 0
    assert empty["researchFields"] == []
    assert empty["panelStatus"]["outputCounts"]["state"] == "ready"

    page, _ = get(gateway, "scholars/1/outputs?type=patent&size=300")
    contracts["OutputPage"].validate(page)
    assert page["total"] == 1 and page["size"] == 100
    assert page["items"][0]["id"] == "102"
    timeline, _ = get(gateway, "scholars/1/timeline")
    contracts["TimelinePage"].validate(timeline)
    assert [item["id"] for item in timeline["items"]] == ["104", "102", "101", "103"]

    get(gateway, "scholars/2", 403)
    get(gateway, "scholars/2", 403, owner)
    get(scholar, "scholars/2", 403, other)
    get(gateway, "scholars/2/outputs", 403)
    get(gateway, "scholars/missing", 404)
    get(gateway, "scholars/1/outputs?page=0", 400)
    get(scholar, "scholars/2", extra=owner)
    get(scholar, "scholars/2/completeness", 401, {"X-User-Id": "7"})
    get(scholar, "scholars/2/completeness", 403, other)
    missing, _ = get(scholar, "scholars/2/completeness", extra=owner)
    contracts["PortalCompleteness"].validate(missing)
    assert {"kind": "missingField", "field": "orcid", "targetId": "2"} in missing["missingItems"]
    public_owner = {**owner, "X-User-Id": "9"}
    completeness, _ = get(scholar, "scholars/1/completeness", extra=public_owner)
    assert {"kind": "missingSource", "field": None, "targetId": "102"} in completeness["missingItems"]
    assert [item["targetId"] for item in completeness["missingItems"] if item["kind"] == "unlinkedOutput"] == ["105"]


def test_four_output_types_and_public_traceability(contracts):
    gateway = os.environ["ASP_C106_TEST_GATEWAY"]
    paper, headers = get(gateway, "outputs/101")
    patent, _ = get(gateway, "outputs/102")
    project, _ = get(gateway, "outputs/103")
    award, _ = get(gateway, "outputs/104")
    for data, kind in zip((paper, patent, project, award), ("paper", "patent", "project", "award"), strict=True):
        contracts["OutputDetail"].validate(data)
        assert data["summary"]["type"] == data["typeDetails"]["type"] == kind

    assert headers["X-Resource-Version"] == "4"
    assert paper["abstract"] == "样本摘要"
    assert paper["summary"]["citationCount"] == 7
    assert [author["authorOrder"] for author in paper["authorships"]] == [1, 2]
    assert paper["authorships"][0]["institutionIds"] == ["11", "12"]
    assert paper["fields"] == ["计算机科学与技术"]
    assert paper["sources"] == [{
        "sourceId": "51", "url": "https://example.org/paper/101", "collectedAt": "2026-12-03T00:00:00Z",
        "externalId": "item-101", "license": "CC BY 4.0", "attribution": "示例目录",
    }]
    assert [link["id"] for link in paper["relatedOutputs"]] == ["104"]
    assert patent["summary"]["relatedDate"] == {"value": "2025-02", "precision": "month"}
    assert patent["typeDetails"]["grantDate"] == {"value": None, "precision": "unknown"}
    assert project["summary"]["relatedDate"] == {"value": None, "precision": "unknown"}
    assert project["typeDetails"]["principal"] == "李示例"
    assert project["typeDetails"]["institution"] == {"id": "13", "name": "依托机构"}
    assert award["typeDetails"]["relatedOutputIds"] == ["101"]
    assert award["typeDetails"]["recipients"] == ["张示例", "李示例"]

    related, _ = get(gateway, "outputs/101/related")
    contracts["RelatedOutputs"].validate(related)
    assert [item["id"] for item in related["items"]] == ["105"]
    assert related["basis"] == "publicTitleAndKeywords"
    completeness, _ = get(gateway, "outputs/101/source-completeness")
    contracts["SourceCompleteness"].validate(completeness)
    assert completeness["sourceCount"] == completeness["registeredSourceCount"] == 2
    assert set(completeness["missingFields"]) == {"url", "license", "attribution"}
    supplement, _ = get(gateway, "outputs/101/supplement")
    contracts["OutputSupplement"].validate(supplement)
    assert supplement["generated"] is False
    for route in ("", "/related", "/source-completeness", "/supplement"):
        get(gateway, "outputs/106" + route, 403)
    get(gateway, "outputs/107", 404)
    get(gateway, "outputs/108", 404)


def test_partial_portal_when_published_index_disappears_and_grant_is_revoked(contracts):
    from etl.merge.database import Database

    endpoint = os.environ["ASP_C106_TEST_ES"]
    gateway = os.environ["ASP_C106_TEST_GATEWAY"]
    scholar = os.environ["ASP_C106_TEST_SCHOLAR"]
    auth = {"X-User-Id": "7", "X-User-Service-Key": os.environ["ASP_C106_TEST_AUTH_KEY"]}
    database = Database.from_env()
    with database.transaction() as db:
        assert db.one("SELECT username FROM sys_user WHERE id=7")["username"] == "fixture-owner-private"
    # 运行器只针对隔离索引 asp_outputs_v106。先模拟该读别名不可用，再恢复。
    def set_alias(action):
        operations = {"actions": [{action: {"index": "asp_outputs_v106", "alias": "asp_outputs"}}]}
        with urlopen(Request(endpoint + "/_aliases", json.dumps(operations).encode(), method="POST",
                             headers={"Content-Type": "application/json"}), timeout=12) as response:
            assert json.load(response)["acknowledged"]

    initial, _ = get(gateway, "scholars/1")
    set_alias("remove")
    try:
        degraded, _ = get(gateway, "scholars/1")
        contracts["ScholarPortal"].validate(degraded)
        assert degraded["researchFields"] == ["0812"]
        assert degraded["outputCounts"] == initial["outputCounts"]
        assert degraded["panelStatus"]["outputCounts"] == {
            "state": "stale", "dataAsOf": initial["panelStatus"]["outputCounts"]["dataAsOf"],
        }
        cold, _ = get(gateway, "scholars/3")
        contracts["ScholarPortal"].validate(cold)
        assert cold["outputCounts"] is None
        assert cold["panelStatus"]["outputCounts"] == {"state": "unavailable", "dataAsOf": None}
        get(gateway, "scholars/1/outputs", 503)
    finally:
        set_alias("add")

    get(scholar, "scholars/2/completeness", extra=auth)
    with database.transaction() as db:
        db.execute("UPDATE clm_portal_grant SET revoked_at=UTC_TIMESTAMP(6) WHERE id=31")
    try:
        get(scholar, "scholars/2/completeness", 403, auth)
        get(scholar, "scholars/2", 403, auth)
    finally:
        with database.transaction() as db:
            db.execute("UPDATE clm_portal_grant SET revoked_at=NULL WHERE id=31")


def test_regular_index_consumer_republishes_references_for_new_output(contracts):
    from etl.events import OutputEvent
    from etl.index.elasticsearch import Elasticsearch
    from etl.index.operations import OutputIndex
    from etl.merge.database import Database

    gateway = os.environ["ASP_C106_TEST_GATEWAY"]
    refs = Path(os.environ["ASP_OUTPUT_REFERENCES"])
    database = Database.from_env()
    es = Elasticsearch(os.environ["ASP_C106_TEST_ES"])
    assert es.active() == "asp_outputs_v106"
    with database.transaction() as db:
        assert db.one("SELECT username FROM sys_user WHERE id=7")["username"] == "fixture-owner-private"
        if db.one("SELECT id FROM out_output WHERE id=110") is None:
            db.execute("INSERT INTO sch_institution (id,name,name_norm) VALUES (16,'新发布机构','新发布机构')")
            db.execute("INSERT INTO sch_field (id,taxonomy_version,code,name,depth) VALUES (17,'fixture','0813','新发布领域',1)")
            db.execute("""
                INSERT INTO out_output (id,output_type,title,date_precision,is_public,updated_at)
                VALUES (110,'paper','新增成果参考验证','unknown',TRUE,'2026-12-06 04:00:00')
                """)
            db.execute("INSERT INTO out_paper (output_id,keywords) VALUES (110,JSON_ARRAY('新发布成果'))")
            db.execute("INSERT INTO out_output_author (id,output_id,scholar_id,author_order) VALUES (212,110,1,1)")
            db.execute("INSERT INTO out_output_author_institution (author_id,institution_id) VALUES (212,16)")
            db.execute("INSERT INTO out_output_field (output_id,field_id,taxonomy_version,is_primary) VALUES (110,17,'fixture',TRUE)")
    index = OutputIndex(database, es, refs)
    event = OutputEvent.model_validate({
        "eventId": "c106-fixture-publication", "eventType": "output.ingested", "version": 1,
        "traceId": "c106-fixture", "producer": "etl-merge", "occurredAt": "2026-12-06T04:00:00Z",
        "payload": {"outputId": "110", "outputVersion": 1, "type": "paper", "scholarIds": ["1"],
                    "sourceIds": [], "change": "created"},
    })
    index.consume(event)
    es.request("POST", "/asp_outputs_v106/_refresh")
    doc = es.request("GET", "/asp_outputs_v106/_doc/110")["_source"]
    assert doc["institution_ids"] == ["16"]
    search, _ = get(gateway, "search/outputs?q=" + quote("新增成果参考验证") + "&type=paper")
    assert search["items"][0]["id"] == "110"
    detail, _ = get(gateway, "outputs/" + search["items"][0]["id"])
    contracts["OutputDetail"].validate(detail)
    assert detail["institutions"] == [{"id": "16", "name": "新发布机构"}]
    assert detail["fields"] == ["新发布领域"]
    scholar_id = detail["authorships"][0]["scholarId"]
    page, _ = get(gateway, f"scholars/{scholar_id}/outputs?type=paper")
    assert {row["id"] for row in page["items"]} == {"101", "110"}
    portal, _ = get(gateway, "scholars/1")
    assert portal["outputCounts"]["paper"] == 2
    assert portal["panelStatus"]["outputCounts"]["dataAsOf"] == "2026-12-06T04:00:00Z"

    # 新学者暂缺上游检索卡时，C1-06 的详情和门户仍可提供当前公开事实。
    with database.transaction() as db:
        if db.one("SELECT id FROM out_output WHERE id=111") is None:
            db.execute("INSERT INTO sch_scholar (id,display_name,name_norm) VALUES (5,'新署名学者','新署名学者')")
            db.execute("""
                INSERT INTO out_output (id,output_type,title,date_precision,is_public,updated_at)
                VALUES (111,'paper','新学者公开成果','unknown',TRUE,'2026-12-06 05:00:00')
                """)
            db.execute("INSERT INTO out_paper (output_id) VALUES (111)")
            db.execute("INSERT INTO out_output_author (id,output_id,scholar_id,author_order) VALUES (213,111,5,1)")
    new_scholar = event.model_copy(update={
        "eventId": "c106-fixture-new-scholar",
        "payload": event.payload.model_copy(update={"outputId": "111", "scholarIds": ["5"]}),
    })
    index.consume(new_scholar)
    es.request("POST", "/asp_outputs_v106/_refresh")
    new_detail, _ = get(gateway, "outputs/111")
    assert new_detail["summary"]["authors"][0]["name"] == "新署名学者"
    new_page, _ = get(gateway, "scholars/5/outputs?type=paper")
    assert new_page["items"][0]["authors"][0]["claimState"] == "unclaimed"
    unaffected, _ = get(gateway, "scholars/1")
    assert unaffected["panelStatus"]["outputCounts"]["dataAsOf"] == "2026-12-06T04:00:00Z"
