"""只读检查分域、聚合及事件契约的本地引用、Schema 和示例。

在仓库根执行 python scripts/check-api-drafts.py；需要 PyYAML、jsonschema。
这不是完整的 OpenAPI 3.1 元模型验证或真实服务契约测试。
"""

from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any
from urllib.parse import unquote, urlsplit

import yaml
from jsonschema import Draft202012Validator, FormatChecker


ROOT = Path(__file__).resolve().parents[1]
CONTRACTS = ROOT / "contracts"
METHODS = {"get", "post", "put", "patch", "delete", "head", "options", "trace"}


def main() -> None:
    documents: dict[Path, Any] = {}
    counters = {"files": 0, "operations": 0, "businessOperations": 0, "requestExamples": 0,
                "references": 0, "schemas": 0, "examplesAndDefaults": 0}

    def read(path: Path) -> Any:
        path = path.resolve()
        if not path.is_relative_to(CONTRACTS.resolve()):
            raise ValueError("引用越出contracts目录")
        if path not in documents:
            documents[path] = yaml.safe_load(path.read_text(encoding="utf-8"))
        return documents[path]

    def resolve_reference(reference: str, source: Path) -> tuple[Any, Path]:
        uri = urlsplit(reference)
        if uri.scheme or uri.netloc or uri.query:
            raise ValueError("本轮只检查本地静态引用")
        target = (source.parent / unquote(uri.path)).resolve() if uri.path else source
        value = read(target)
        fragment = unquote(uri.fragment)
        if fragment and not fragment.startswith("/"):
            raise ValueError("本轮未支持非JSON Pointer锚点")
        for part in fragment.split("/")[1:]:
            token = part.replace("~1", "/").replace("~0", "~")
            value = value[int(token)] if isinstance(value, list) else value[token]
        return value, target

    def expand(value: Any, source: Path, stack: tuple[str, ...] = ()) -> Any:
        if isinstance(value, list):
            return [expand(item, source, stack) for item in value]
        if not isinstance(value, dict):
            return value
        if "$ref" in value:
            target, target_path = resolve_reference(value["$ref"], source)
            key = str(target_path) + "#" + value["$ref"].split("#")[-1]
            if key in stack:
                raise ValueError("本轮展开器不支持循环引用")
            expanded = expand(target, target_path, stack + (key,))
            siblings = {k: expand(v, source, stack) for k, v in value.items() if k != "$ref"}
            # 草案中Schema的$ref同级约束按JSON Schema组合，避免覆盖目标约束。
            return {"allOf": [expanded, siblings]} if siblings else expanded
        return {key: expand(item, source, stack) for key, item in value.items()}

    def inspect(value: Any, source: Path) -> None:
        if isinstance(value, list):
            for item in value:
                inspect(item, source)
        elif isinstance(value, dict):
            if "$ref" in value:
                resolve_reference(value["$ref"], source)
                counters["references"] += 1
            if "schema" in value:
                schema = expand(value["schema"], source)
                Draft202012Validator.check_schema(schema)
                validator = Draft202012Validator(schema, format_checker=FormatChecker())
                if "example" in value:
                    validator.validate(value["example"])
                    counters["examplesAndDefaults"] += 1
                for example in value.get("examples", {}).values():
                    if "value" in example:
                        validator.validate(example["value"])
                        counters["examplesAndDefaults"] += 1
                if isinstance(schema, dict) and "default" in schema:
                    validator.validate(schema["default"])
                    counters["examplesAndDefaults"] += 1
            for item in value.values():
                inspect(item, source)

    operation_ids: set[str] = set()
    openapi = CONTRACTS / "openapi"
    services = ("common", "core", "auth", "search", "scholar", "output", "admin", "stats")
    for service in services:
        path = openapi / f"{service}.openapi.yaml"
        doc = read(path)
        assert doc["openapi"] == "3.1.0", path.name
        assert doc["info"]["title"] and doc["info"]["version"], path.name
        assert isinstance(doc["paths"], dict), path.name
        counters["files"] += 1
        inspect(doc, path)
        for schema in doc.get("components", {}).get("schemas", {}).values():
            Draft202012Validator.check_schema(expand(schema, path))
            counters["schemas"] += 1
        for route, methods in doc["paths"].items():
            assert route.startswith("/"), route
            for method, operation in methods.items():
                if method not in METHODS:
                    continue
                opid = operation["operationId"]
                assert opid not in operation_ids, opid
                operation_ids.add(opid)
                counters["operations"] += 1
                if path.name not in {"core.openapi.yaml", "common.openapi.yaml"}:
                    counters["businessOperations"] += 1
                    assert doc["info"]["version"] == "1.0.0" or doc["info"]["version"].endswith("-draft"), path.name
                placeholders = set(re.findall(r"\{([^{}]+)\}", route))
                params = operation.get("parameters", []) + methods.get("parameters", [])
                path_params = {p["name"] for p in params if p.get("in") == "path" and p.get("required")}
                assert placeholders == path_params, (route, placeholders, path_params)
                for auth in operation.get("security", []):
                    assert set(auth) <= set(doc["components"]["securitySchemes"]), opid
                assert any(str(code).startswith("2") for code in operation["responses"]), opid
                request_example = operation["x-request-example"]
                assert request_example["method"] == method.upper(), opid
                assert re.fullmatch(re.sub(r"\\\{[^{}]+\\\}", "[^/]+", re.escape(route)),
                                    request_example["path"]), opid
                for parameter in params:
                    location = parameter["in"]
                    if location not in {"query", "header"}:
                        continue
                    examples = request_example.get("query" if location == "query" else "headers", {})
                    name = parameter["name"]
                    assert not parameter.get("required") or name in examples, (opid, name)
                    if name in examples:
                        Draft202012Validator(expand(parameter["schema"], path),
                                             format_checker=FormatChecker()).validate(examples[name])
                counters["requestExamples"] += 1
    assert counters["businessOperations"] == 55 and counters["operations"] == 57, counters
    assert not read(openapi / "common.openapi.yaml")["paths"], "共享契约只定义组件"

    # 聚合与分域都要可独立解析，聚合的操作全集与分域保持一致。
    bundle = read(openapi / "bundle.openapi.json")
    aggregate_path = openapi / "scholaris.openapi.yaml"
    aggregate = read(aggregate_path)
    assert bundle == aggregate, "单文件 YAML 与 JSON 聚合不一致"
    inspect(aggregate, aggregate_path)
    aggregate_ids = {op["operationId"] for methods in aggregate["paths"].values()
                     for method, op in methods.items() if method in METHODS}
    assert aggregate_ids == operation_ids, "聚合操作与分域不一致"
    auth_json_path = openapi / "auth.openapi.json"
    auth_json = read(auth_json_path)
    inspect(auth_json, auth_json_path)
    assert {op["operationId"] for methods in auth_json["paths"].values() for op in methods.values()} == {
        "register", "login", "refreshToken", "logout", "getCurrentUser"
    }, "认证 JSON 操作与认证分域不一致"

    # 校验事件名、发布订阅角色、信封和条目所声明的业务幂等键。
    event_path = CONTRACTS / "events" / "scholaris.asyncapi.yaml"
    events = read(event_path)
    assert events["asyncapi"] == "3.0.0" and len(events["channels"]) == 16
    inspect(events, event_path)
    for name, channel in events["channels"].items():
        assert channel["address"] == name and channel["x-idempotency-key"] == ["eventId"]
        operations = [op for op in events["operations"].values()
                      if op["channel"]["$ref"] == f"#/channels/{name}"]
        assert [op["x-service"] for op in operations if op["action"] == "send"] == [channel["x-producer"]]
        assert {op["x-service"] for op in operations if op["action"] == "receive"} == set(channel["x-consumers"])
        message, _ = resolve_reference(next(iter(channel["messages"].values()))["$ref"], event_path)
        schema = expand(message["payload"], event_path)
        Draft202012Validator.check_schema(schema)
        fields = schema["allOf"][1]["properties"]
        assert fields["eventType"]["const"] == name and fields["producer"]["const"] == channel["x-producer"]
        assert set(channel["x-business-key"]) <= set(fields["payload"]["required"]), name
    print(json.dumps({"result": "passed", **counters,
                      "aggregateSchemas": len(aggregate["components"]["schemas"]), "eventChannels": len(events["channels"]),
                      "scope": "structure, local refs, schemas, examples/defaults; excludes full OpenAPI validation and runtime"},
                     ensure_ascii=False))


if __name__ == "__main__":
    main()
