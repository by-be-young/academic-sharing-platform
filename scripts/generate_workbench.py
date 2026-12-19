"""从冻结的认领和管理 OpenAPI 生成工作台类型及网关调用。"""
import json
from pathlib import Path
from typing import Any

import yaml

ROOT = Path(__file__).resolve().parents[1]
API = ROOT / "apps/web/src/api/workbench.ts"


def ts(schema: dict[str, Any]) -> str:
    """保留可空、枚举、交叉类型与必填字段。"""
    if "$ref" in schema:
        return schema["$ref"].split("/")[-1]
    if "enum" in schema:
        return " | ".join(json.dumps(x) for x in schema["enum"])
    for key in ("anyOf", "oneOf", "allOf"):
        if key in schema and not schema.get("properties"):
            return (" & " if key == "allOf" else " | ").join(ts(x) for x in schema[key])
    kind = schema.get("type")
    if isinstance(kind, list):
        return " | ".join(ts(dict(schema, type=x)) for x in kind)
    if kind == "array":
        return "Array<" + ts(schema["items"]) + ">"
    if schema.get("properties"):
        fields = [k + ("" if k in schema.get("required", []) else "?") + ": " + ts(v)
                  for k, v in schema["properties"].items()]
        return "{ " + "; ".join(fields) + " }"
    return {"integer": "number", "object": "Record<string, unknown>"}.get(kind, kind or "unknown")


def generate() -> None:
    """统一使用现有 request 处理认证、信封与追踪标识。"""
    lines = ["// 由 scripts/generate_workbench.py 生成，请修改契约或生成器。", "import { request } from './client'",
             "type Id = string"]
    for domain in ("scholar", "admin"):
        spec = yaml.safe_load((ROOT / f"contracts/openapi/{domain}.openapi.yaml").read_text(encoding="utf8"))
        for name, schema in spec["components"]["schemas"].items():
            if domain == "admin" or name.startswith("Claim") or name == "Evidence":
                lines.append(f"export type {name} = {ts(schema)}")
        for path, methods in spec["paths"].items():
            if domain == "scholar" and "claim" not in path:
                continue
            for method, op in methods.items():
                if method not in ("get", "post") or op["operationId"] == "readClaimEvidence":
                    continue
                params, options = [], []
                if "{id}" in path:
                    params.append("id: Id")
                query = [p["name"] + "?: " + ts(p["schema"]) for p in op.get("parameters", []) if p["in"] == "query"]
                if query:
                    params.append("query: { " + "; ".join(query) + " } = {}")
                    options.append("query")
                if method == "post":
                    body = op["requestBody"]["content"]
                    params.append("body: " + ("FormData" if "multipart/form-data" in body else ts(body["application/json"]["schema"])))
                    options.extend(["method: 'POST'", "body"])
                    if any(p["name"] == "Idempotency-Key" for p in op.get("parameters", [])):
                        params.append("idempotencyKey = crypto.randomUUID()")
                        options.append("idempotencyKey")
                response = next(iter(op["responses"].values()))["content"]["application/json"]["schema"]
                url = path.replace("{id}", "${encodeURIComponent(id)}")
                lines.extend(["", "/** " + op["summary"] + " */",
                              f"export const {op['operationId']} = ({', '.join(params)}) =>",
                              "    request<" + ts(response["properties"]["data"]) + ">(`" + url + "`, { " + ", ".join(options) + " })"])
    API.write_text("\n".join(lines) + "\n", encoding="utf8")


if __name__ == "__main__":
    generate()
