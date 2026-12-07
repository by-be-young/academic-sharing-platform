"""用冻结契约校验页面样例，防止手写信封、字段或枚举偏离规范。"""
import json
from pathlib import Path
import jsonschema
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012
import pytest
import yaml

ROOT = Path(__file__).resolve().parents[2]
CONTRACTS = ROOT / "contracts/openapi"


@pytest.mark.parametrize("filename,path,method,status", [
    ("07-create.json", "/api/v1/admin/collection/tasks", "post", "202"),
    ("09-preview.json", "/api/v1/admin/governance/{id}/preview", "post", "200"),
    ("09-execute.json", "/api/v1/admin/governance/{id}/execute", "post", "200"),
    ("10-audit.json", "/api/v1/admin/audit", "get", "200"),
])
def test_page_response_schema(filename, path, method, status):
    documents = {p.name: yaml.safe_load(p.read_text(encoding="utf-8")) for p in [CONTRACTS / "admin.openapi.yaml", CONTRACTS / "common.openapi.yaml"]}
    registry = Registry().with_resources(("https://contracts.invalid/" + name, Resource.from_contents(body, default_specification=DRAFT202012)) for name, body in documents.items())
    schema = documents["admin.openapi.yaml"]["paths"][path][method]["responses"][status]["content"]["application/json"]["schema"]
    # 原位置的本地引用继续在整个 OpenAPI 文档中解析。
    schema_ref = {"$ref": "https://contracts.invalid/admin.openapi.yaml#/paths/" + path.replace("~", "~0").replace("/", "~1")
                  + "/" + method + "/responses/" + status + "/content/application~1json/schema"}
    sample = json.loads((ROOT / "services/admin-service/examples" / filename).read_text(encoding="utf-8"))
    assert schema
    jsonschema.Draft202012Validator(schema_ref, registry=registry, format_checker=jsonschema.FormatChecker()).validate(sample)
