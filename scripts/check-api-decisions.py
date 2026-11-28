"""只读验证2026-11-14接口决定的契约边界；不运行业务或请求网络。

仓库根执行 python scripts/check-api-decisions.py；依赖与check-api-drafts.py相同。
正反例用于拦截宽松Schema造成的误用，不代替完整OpenAPI或业务实现验收。
"""

from __future__ import annotations

import json
from copy import deepcopy
from pathlib import Path
from typing import Any

import yaml
from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012


ROOT = Path(__file__).resolve().parents[1]
OPENAPI = ROOT / "contracts" / "openapi"


def main() -> None:
    """只加载本地契约，按真实错误边界检查接受与拒绝结果。"""
    docs = {p.stem.split(".")[0]: yaml.safe_load(p.read_text(encoding="utf-8"))
            for p in OPENAPI.glob("*.openapi.yaml")}
    registry: Registry = Registry().with_resources(
        ((OPENAPI / f"{name}.openapi.yaml").as_uri(),
         Resource.from_contents(doc, default_specification=DRAFT202012))
        for name, doc in docs.items()
    )
    count = 0

    def schema(name: str, pointer: str) -> Draft202012Validator:
        reference = (OPENAPI / f"{name}.openapi.yaml").as_uri() + "#" + pointer
        return Draft202012Validator({"$ref": reference}, registry=registry,
                                    format_checker=FormatChecker())

    def case(label: str, validator: Draft202012Validator, value: Any, valid: bool) -> None:
        nonlocal count
        errors = list(validator.iter_errors(value))
        if bool(errors) == valid:
            detail = errors[0].message if errors else "意外接受非法数据"
            raise AssertionError(f"contracts/openapi/{label.split()[0]}.openapi.yaml ({label}): {detail}")
        count += 1

    ids = schema("common", "/components/schemas/Id")
    for value in ["a", "task-1_A", "x" * 64]:
        case("common ID合法", ids, value, True)
    for value in ["", "x" * 65, "雷俊杰", "a/b", "a b", "a\n", 1]:
        case("common ID非法", ids, value, False)

    evidence = schema("scholar", "/components/schemas/Evidence")
    for size, valid in [(1, True), (5000000, True), (5000001, False), (0, False)]:
        case("scholar 材料字节", evidence,
             {"id": "evidence-1", "mediaType": "application/pdf", "sizeBytes": size}, valid)
    case("scholar 材料格式", evidence,
         {"id": "evidence-1", "mediaType": "text/plain", "sizeBytes": 1}, False)

    codes = {400: [40001], 401: [40101], 403: [40301], 404: [40401],
             409: list(range(40901, 40907)), 413: [41301], 415: [41501],
             422: [42201], 429: [42901], 500: [50001], 502: [50201], 503: [50301]}
    for http, allowed in codes.items():
        validator = schema("common", f"/components/responses/Error{http}/content/application~1json/schema")
        for code in allowed:
            case(f"common HTTP{http}业务码", validator,
                 {"code": code, "message": "example", "details": [], "traceId": "trace-1"}, True)
        case(f"common HTTP{http}拒绝错码", validator,
             {"code": http, "message": "example", "details": [], "traceId": "trace-1"}, False)

    portal = schema("scholar", "/components/schemas/ScholarPortal")
    timestamp = "2026-11-14T02:00:00Z"
    partial = {"scholar": {"id": "scholar-1", "name": "示例学者",
                           "institutionNames": [], "claimState": "unclaimed", "orcid": None},
               "version": 1,
               "researchFields": ["0812"], "outputCounts": None,
               "panelStatus": {"researchFields": {"state": "ready", "dataAsOf": timestamp},
                               "outputCounts": {"state": "unavailable", "dataAsOf": None}}}
    case("scholar 明确局部失败", portal, partial, True)
    wrong = deepcopy(partial)
    wrong["outputCounts"] = {k: 0 for k in ["paper", "patent", "project", "award"]}
    case("scholar 失败不能装零", portal, wrong, False)
    wrong = deepcopy(partial)
    wrong["panelStatus"]["researchFields"]["dataAsOf"] = None
    case("scholar 可用板块必须真实时点", portal, wrong, False)
    wrong = deepcopy(partial)
    wrong["panelStatus"]["researchFields"]["state"] = "stale"
    case("scholar 旧值保留旧时点", portal, wrong, True)

    meta = {"snapshotId": "snapshot-1", "metricVersion": "v1", "dataAsOf": timestamp,
            "generatedAt": timestamp, "scope": {"yearFrom": 2020, "yearTo": 2026,
            "field": "0812", "institutionId": None}, "isMock": True}
    rankings = schema("stats", "/components/schemas/Rankings")
    zero = {"state": "ready", "snapshot": {"meta": meta, "dataStatus": "no_data",
            "result": [], "page": 1, "size": 20, "total": 0}}
    case("stats 可用零数据", rankings, zero, True)
    for state, valid in [("not_generated", True), ("ready", False), ("refresh_failed", True)]:
        case("stats 快照缺失状态", rankings, {"state": state, "snapshot": None}, valid)
    wrong = deepcopy(zero)
    wrong["snapshot"]["size"] = 101
    case("stats 生效页大小不可超100", rankings, wrong, False)
    wrong = deepcopy(zero)
    wrong["state"] = "not_generated"
    case("stats 未生成不可伪装快照", rankings, wrong, False)

    network = schema("stats", "/components/schemas/Network")
    graph = {"state": "ready", "snapshot": {"meta": meta, "dataStatus": "available",
             "result": {"nodes": [], "edges": [], "calculationNodeCount": 500}}}
    node = {"id": "scholar-1", "name": "示例", "degreeCentrality": 0}
    edge = {"source": "scholar-1", "target": "scholar-2", "sharedOutputCount": 1}
    graph["snapshot"]["result"].update({"nodes": [node] * 500, "edges": [edge] * 5000})
    case("stats 图规模边界", network, graph, True)
    wrong = deepcopy(graph)
    wrong["snapshot"]["result"]["nodes"].append(node)
    case("stats 图节点超限", network, wrong, False)
    wrong = deepcopy(graph)
    wrong["snapshot"]["result"]["edges"].append(edge)
    case("stats 图边超限", network, wrong, False)

    action = docs["admin"]["paths"]["/api/v1/admin/collection/tasks/{id}/actions"]["post"]
    assert any(p["name"] == "Idempotency-Key" and p["required"]
               for p in action["parameters"]), "contracts/openapi/admin.openapi.yaml: 动作缺必填幂等键"
    count += 1
    action_schema = schema("admin", "/components/schemas/CollectionTaskAction")
    case("admin 动作必须版本", action_schema, {"action": "stop", "reason": "示例"}, False)
    case("admin 动作有效版本", action_schema,
         {"action": "stop", "version": 1, "reason": "示例"}, True)

    # T-01 新边界覆盖筛选数组、认证会话、采集状态和人工审核清单。
    for service, route, names in [
        ("search", "/api/v1/search/outputs", {"type", "field", "institutionId"}),
        ("search", "/api/v1/search/scholars", {"field", "institutionId"}),
    ]:
        filtered = [p for p in docs[service]["paths"][route]["get"]["parameters"] if p["name"] in names]
        assert {p["name"] for p in filtered} == names
        for p in filtered:
            assert p["schema"]["type"] == "array" and p["style"] == "form" and p["explode"] is True
            assert "OR" in p["description"]
            count += 1
    auth_paths = docs["auth"]["paths"]
    for route in ("refresh", "logout"):
        assert auth_paths[f"/api/v1/auth/{route}"]["post"]["security"] == [{"refreshCookie": [], "csrfHeader": []}]
        count += 1
    review = schema("scholar", "/components/schemas/ClaimReview")
    checked = {"decision": "approve", "version": 1, "reason": "依据齐备",
               "checkClear": True, "checkValid": True, "checkConsistent": True}
    case("scholar 审核清单齐全", review, checked, True)
    case("scholar 缺审核清单", review, {k: v for k, v in checked.items() if k != "checkValid"}, False)
    case("scholar 未通过清单不可批准", review, checked | {"checkValid": False}, False)
    task = schema("admin", "/components/schemas/CollectionTask")
    task_example = docs["admin"]["paths"]["/api/v1/admin/collection/tasks"]["post"]["responses"]["202"][
        "content"]["application/json"]["example"]["data"]
    case("admin 采集任务受理", task, task_example, True)
    case("admin 部分成功属于结果", task,
         task_example | {"status": "SUCCESS", "resultStatus": "partial_success"}, True)
    case("admin 部分成功不可成为第七态", task, task_example | {"status": "PARTIAL_SUCCESS"}, False)
    audit = schema("admin", "/components/schemas/AuditEvent")
    audit_example = {"id": "audit-1", "traceId": "trace-1", "actorType": "account", "actorId": "account-1",
                     "action": "review", "objectType": "claim", "objectId": "claim-1", "detail": "审核通过",
                     "beforeValue": {"status": "pending_review"}, "afterValue": {"status": "approved"},
                     "result": "success", "createdAt": timestamp}
    case("admin 审计前后值", audit, audit_example, True)
    case("admin 审计追踪号必填", audit, {k: v for k, v in audit_example.items() if k != "traceId"}, False)
    detail = schema("output", "/components/schemas/OutputDetail")
    output_examples = docs["output"]["paths"]["/api/v1/outputs/{id}"]["get"]["responses"]["200"][
        "content"]["application/json"]["examples"]
    assert set(output_examples) == {"paper", "patent", "project", "award"}
    for kind, example in output_examples.items():
        data = example["value"]["data"]
        case(f"output {kind} 类型扩展", detail, data, True)
        mismatch = data | {"typeDetails": data["typeDetails"] | {
            "type": "patent" if kind == "paper" else "paper"
        }}
        case(f"output {kind} 拒绝类型错配", detail, mismatch, False)
    # T-06 前置收口：申请快照、受控依据与类型日期精度的正反例。
    claim = schema("scholar", "/components/schemas/ClaimRequest")
    application = {"scholarId": "scholar-1", "evidenceIds": [], "previousApplicationId": None,
                   "applicantName": "示例申请人", "institution": None,
                   "contactEmail": "applicant@example.org", "statement": "",
                   "selectedOutputIds": []}
    case("scholar 空材料与空佐证合法", claim, application, True)
    for key in ("applicantName", "contactEmail", "statement", "selectedOutputIds", "institution"):
        case("scholar 申请快照字段必填", claim, {k: v for k, v in application.items() if k != key}, False)
    case("scholar 邮箱格式", claim, application | {"contactEmail": "invalid"}, False)
    case("scholar 佐证去重", claim, application | {"selectedOutputIds": ["output-1", "output-1"]}, False)
    case("scholar 拒绝伪造申请账号", claim, application | {"applicantId": "other"}, False)
    evidence_ref = schema("admin", "/components/schemas/GovernanceEvidence")
    safe_evidence = {"kind": "source_record", "referenceId": "record-1", "summary": "脱敏依据"}
    case("admin 治理依据", evidence_ref, safe_evidence, True)
    case("admin 不返回原始存储地址", evidence_ref, safe_evidence | {"url": "https://example.org/private"}, False)
    case("admin 依据类型限制", evidence_ref, safe_evidence | {"kind": "credential"}, False)
    visibility = schema("scholar", "/components/schemas/PortalVisibility")
    visibility_value = {"version": 1, "portalInformation": "public", "claimEvidence": "authorized_only"}
    case("scholar 材料限制授权", visibility, visibility_value, True)
    case("scholar 材料拒绝公开", visibility, visibility_value | {"claimEvidence": "public"}, False)
    project_date = schema("output", "/components/schemas/ProjectDetails/properties/startDate")
    for value, precision, valid in [("2026-11-29", "day", True), (None, "unknown", True),
                                     ("2026", "year", False), ("2026-11", "month", False)]:
        case("output 专属DATE保留精度", project_date, {"value": value, "precision": precision}, valid)
    print(json.dumps({"result": "passed", "boundaryCases": count,
                      "scope": "local schema and required-header regressions; excludes runtime"},
                     ensure_ascii=False))


if __name__ == "__main__":
    main()
