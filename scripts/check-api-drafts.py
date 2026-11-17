"""只读检查接口设计草案的本地引用、结构、JSON Schema和已有示例。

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
    counters = {"files": 0, "operations": 0, "businessOperations": 0,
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
    for path in sorted((CONTRACTS / "openapi").glob("*.openapi.yaml")):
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
                    assert doc["info"]["version"].endswith("-draft"), path.name
                placeholders = set(re.findall(r"\{([^{}]+)\}", route))
                params = operation.get("parameters", []) + methods.get("parameters", [])
                path_params = {p["name"] for p in params if p.get("in") == "path" and p.get("required")}
                assert placeholders == path_params, (route, placeholders, path_params)
                for auth in operation.get("security", []):
                    assert set(auth) <= set(doc["components"]["securitySchemes"]), opid
                assert any(str(code).startswith("2") for code in operation["responses"]), opid
    print(json.dumps({"result": "passed", **counters,
                      "scope": "structure, local refs, schemas, examples/defaults; excludes full OpenAPI validation and runtime"},
                     ensure_ascii=False))


if __name__ == "__main__":
    main()
