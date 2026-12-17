"""页面 06 与真实 HTTP 捕获按统计分域唯一 Schema 验证。"""
from __future__ import annotations

import json
from pathlib import Path

import pytest
import yaml
from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

ROOT = Path(__file__).resolve().parents[2]
ORIGIN = "https://contracts.invalid/"
EXAMPLES = ROOT / "services/stats-service/06-responses.json"
OPERATIONS = {"getScholarNetwork", "getNetworkPath", "getNetworkCentrality", "getFieldForecast"}


@pytest.fixture(scope="module")
def contract():
    registry = Registry()
    documents = {}
    for name in ("common", "stats"):
        filename = name + ".openapi.yaml"
        document = yaml.safe_load((ROOT / "contracts/openapi" / filename).read_text(encoding="utf-8"))
        documents[name] = document
        registry = registry.with_resource(ORIGIN + filename, Resource(document, DRAFT202012))
    validators = {}
    for path, methods in documents["stats"]["paths"].items():
        operation = methods["get"]
        if operation["operationId"] not in OPERATIONS:
            continue
        assert any(parameter["name"] == "snapshotId" for parameter in operation["parameters"])
        for status, response in operation["responses"].items():
            if "$ref" in response:
                filename, pointer = response["$ref"].split("#", 1)
                reference = ORIGIN + Path(filename).name + "#" + pointer + "/content/application~1json/schema"
            else:
                pointer = path.replace("~", "~0").replace("/", "~1")
                reference = (ORIGIN + "stats.openapi.yaml#/paths/" + pointer
                             + "/get/responses/" + status + "/content/application~1json/schema")
            validators[operation["operationId"], int(status)] = Draft202012Validator(
                {"$ref": reference}, registry=registry, format_checker=FormatChecker())
    return validators, registry


def validate_captures(validators, captures):
    assert {item["operationId"] for item in captures if item["status"] == 200} == OPERATIONS
    assert {200, 400, 404, 422} <= {item["status"] for item in captures}
    for item in captures:
        validators[item["operationId"], item["status"]].validate(item["body"])
    assert any(item["body"].get("data", {}).get("state") == "no_path" for item in captures)
    assert any(item["body"].get("data", {}).get("state") == "prediction_unavailable" for item in captures)


def test_page_06_response_examples(contract):
    validators, _ = contract
    validate_captures(validators, json.loads(EXAMPLES.read_text(encoding="utf-8")))


def test_live_four_operations_and_errors(contract):
    validators, _ = contract
    capture = ROOT / "services/stats-service/target/c2-02-live-responses.json"
    if not capture.is_file():
        pytest.skip("先执行 stats-service Maven verify，生成真实 HTTP 捕获")
    validate_captures(validators, json.loads(capture.read_text(encoding="utf-8")))


def test_forecast_requires_snapshot_id_and_rejects_invented_fields(contract):
    _, registry = contract
    validator = Draft202012Validator(
        {"$ref": ORIGIN + "stats.openapi.yaml#/components/schemas/FieldForecast"}, registry=registry)
    valid = {"state": "insufficient_data", "snapshotId": None, "history": [], "forecast": [],
             "method": None, "mae": None, "baselineMae": None}
    validator.validate(valid)
    assert not validator.is_valid({key: value for key, value in valid.items() if key != "snapshotId"})
    assert not validator.is_valid(valid | {"trainingPeriods": []})
