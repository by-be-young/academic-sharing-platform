"""逐条校验页面 03 样例和隔离联调捕获的六项操作实际响应。"""
import json
import os
from pathlib import Path

import pytest
import yaml
from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

ROOT = Path(__file__).resolve().parents[2]
ORIGIN = "https://contracts.invalid/"
SAMPLES = {
    "03-portal-updated.json": ("updateScholarPortal", "200"),
    "03-output-created.json": ("createOutput", "201"),
    "03-output-updated.json": ("updateOutput", "200"),
    "03-output-unlinked.json": ("unlinkScholarOutput", "200"),
    "03-visibility-updated.json": ("setPortalVisibility", "200"),
    "03-completeness.json": ("getPortalCompleteness", "200"),
    "03-forbidden.json": ("updateScholarPortal", "403"),
    "03-version-conflict.json": ("updateOutput", "409"),
}


@pytest.fixture(scope="module")
def schemas():
    registry = Registry()
    documents = {}
    for name in ("common", "output", "scholar"):
        filename = name + ".openapi.yaml"
        document = yaml.safe_load((ROOT / "contracts/openapi" / filename).read_text(encoding="utf-8"))
        documents[name] = document
        registry = registry.with_resource(ORIGIN + filename, Resource(document, DRAFT202012))
    validators = {}
    for path, methods in documents["scholar"]["paths"].items():
        for method, operation in methods.items():
            if not isinstance(operation, dict) or "operationId" not in operation:
                continue
            for status, response in operation["responses"].items():
                if "$ref" in response:
                    target_file, pointer = response["$ref"].split("#", maxsplit=1)
                    filename = Path(target_file).name
                    reference = ORIGIN + filename + "#" + pointer + "/content/application~1json/schema"
                    validators[operation["operationId"], str(status)] = Draft202012Validator(
                        {"$ref": reference}, registry=registry, format_checker=FormatChecker())
                    continue
                pointer = path.replace("~", "~0").replace("/", "~1")
                reference = (ORIGIN + "scholar.openapi.yaml#/paths/" + pointer + "/" + method
                             + "/responses/" + str(status) + "/content/application~1json/schema")
                validators[operation["operationId"], str(status)] = Draft202012Validator(
                    {"$ref": reference}, registry=registry, format_checker=FormatChecker())
    return validators


@pytest.mark.parametrize("filename,operation", SAMPLES.items())
def test_page_03_response_examples(schemas, filename, operation):
    sample = json.loads((ROOT / "services/scholar-service/examples" / filename).read_text(encoding="utf-8"))
    schemas[operation].validate(sample)


def test_live_six_operations_and_errors(schemas):
    capture = os.environ.get("ASP_C205_RESPONSE_FILE") or str(
        ROOT / "services/scholar-service/target/c2-05-live-responses.json")
    if not Path(capture).is_file():
        pytest.skip("先执行 scholar-service Maven 集成测试以捕获六项操作的 HTTP 响应")
    responses = json.loads(Path(capture).read_text(encoding="utf-8"))
    expected = {operation for operation, status in SAMPLES.values() if status in ("200", "201")}
    successful = {item["operationId"] for item in responses if item["status"] in (200, 201)}
    assert successful == expected
    assert {403, 409} <= {item["status"] for item in responses}
    for item in responses:
        schemas[item["operationId"], str(item["status"])].validate(item["body"])
