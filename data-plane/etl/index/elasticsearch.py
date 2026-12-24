"""基于 Elasticsearch REST API 的版本写入、对账与别名维护。"""
import base64
import json
import logging
import os
import re
from pathlib import Path
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from etl.index.facts import Projection

ALIAS = "asp_outputs"
INDEX_NAME = re.compile(r"asp_outputs_v([1-9][0-9]*)")
LOG = logging.getLogger(__name__)


def same_projection(stored: dict[str, Any], expected: dict[str, Any]) -> bool:
    """接纳旧物理索引缺少可选时间字段，继续严格比较所有业务字段。"""
    if "updated_at" not in stored and "updated_at" in expected:
        return stored == {key: value for key, value in expected.items() if key != "updated_at"}
    return stored == expected


class EsError(RuntimeError):
    def __init__(self, status: int, body: dict[str, Any]):
        self.status, self.body = status, body
        error = body.get("error", {})
        kind = error.get("type", "") if isinstance(error, dict) else error
        super().__init__(f"Elasticsearch HTTP {status} {kind}".strip())


class Elasticsearch:
    def __init__(self, endpoint: str, user: str = "", password: str = ""):
        self.endpoint = endpoint.rstrip("/")
        self.headers = {"Content-Type": "application/json"}
        if user:
            token = base64.b64encode(f"{user}:{password}".encode()).decode()
            self.headers["Authorization"] = "Basic " + token

    @classmethod
    def from_env(cls) -> "Elasticsearch":
        return cls(os.environ.get("ASP_ES_ENDPOINT", "http://127.0.0.1:9200"),
                   os.environ.get("ASP_ES_USER", ""), os.environ.get("ASP_ES_PASSWORD", ""))

    def request(self, method: str, path: str, data: Any = None) -> dict[str, Any]:
        body = None if data is None else json.dumps(data, ensure_ascii=False).encode()
        try:
            with urlopen(Request(self.endpoint + path, body, self.headers, method=method), timeout=60) as response:
                return json.load(response)
        except HTTPError as error:
            content = error.read()
            try:
                payload = json.loads(content)
            except (ValueError, UnicodeError):
                payload = {}
            raise EsError(error.code, payload) from error
        except (URLError, TimeoutError) as error:
            raise EsError(503, {}) from error

    def active(self) -> str | None:
        try:
            body = self.request("GET", f"/_alias/{ALIAS}")
        except EsError as error:
            if error.status == 404:
                return None
            raise
        if len(body) != 1 or not INDEX_NAME.fullmatch(next(iter(body))):
            raise RuntimeError(f"{ALIAS} 必须指向唯一版本化物理索引")
        return next(iter(body))

    def create(self, index: str, template_path: Path) -> None:
        """复用冻结 Mapping 和分析器，别名由校验后的原子操作统一分配。"""
        version = require_index(index)
        existing = self.request("GET", f"/_resolve/index/{ALIAS}_v*?expand_wildcards=all")
        if any(int(match.group(1)) >= version for item in existing["indices"]
               if (match := INDEX_NAME.fullmatch(item["name"]))):
            raise ValueError("新物理索引版本必须高于所有已建版本")
        template = json.loads(template_path.read_text(encoding="utf-8"))
        template["template"].pop("aliases", None)
        self.request("PUT", "/_index_template/" + ALIAS, template)
        body: dict[str, Any] = {"aliases": {}}
        if self.request("GET", "/_cluster/health")["number_of_data_nodes"] == 1:
            body["settings"] = {"number_of_replicas": 0}
        result = self.request("PUT", "/" + index + "?wait_for_active_shards=1", body)
        if not result["acknowledged"]:
            raise RuntimeError(f"物理索引创建未确认 {index}")
        if not result["shards_acknowledged"]:
            # 单节点开发编排暂时无法分配全部副本，至少等待主分片可写后再继续。
            self.request("GET", f"/_cluster/health/{index}?wait_for_status=yellow&timeout=60s")

    def write(self, index: str, projection: Projection) -> None:
        """ES 外部版本比较在主分片原子执行，同版本及更旧版本绝不覆盖。"""
        require_index(index)
        path = f"/{index}/_doc/{projection.output_id}"
        try:
            self.request("PUT", f"{path}?version={projection.version}&version_type=external", projection.document)
        except EsError as error:
            if error.status != 409:
                raise
            stored = self.request("GET", path)
            if stored["_version"] == projection.version and not same_projection(stored["_source"], projection.document):
                LOG.warning("成果同版本投影内容不一致 index=%s outputId=%s version=%s",
                            index, projection.output_id, projection.version)

    def verify(self, index: str, expected: list[Projection]) -> None:
        """逐条核对版本和源字段，覆盖按类型、来源、领域统计所依赖的值。"""
        result = self.request("POST", f"/{index}/_mget", {"ids": [item.output_id for item in expected]})
        for actual, item in zip(result["docs"], expected, strict=True):
            if (not actual.get("found") or actual["_version"] != item.version
                    or not same_projection(actual["_source"], item.document)):
                raise RuntimeError(f"索引对账失败 index={index} outputId={item.output_id} version={item.version}")

    def verify_count(self, index: str, total: int) -> None:
        self.request("POST", f"/{index}/_refresh")
        result = self.request("GET", f"/{index}/_count")
        if result["_shards"]["failed"] or result["count"] != total:
            raise RuntimeError(f"索引计数对账失败 index={index} expected={total} actual={result['count']}")

    def route(self, previous: str | None, target: str | None) -> None:
        actions: list[dict[str, Any]] = []
        if previous is not None:
            actions.append({"remove": {"index": previous, "alias": ALIAS, "must_exist": True}})
        if target is not None:
            actions.append({"add": {"index": target, "alias": ALIAS, "is_write_index": False}})
        result = self.request("POST", "/_aliases?master_timeout=5s&timeout=5s", {"actions": actions})
        if not result["acknowledged"] or result.get("errors"):
            raise RuntimeError("Elasticsearch 未确认成果别名切换")


def require_index(name: str) -> int:
    match = INDEX_NAME.fullmatch(name)
    if match is None:
        raise ValueError("只允许操作版本化成果物理索引 asp_outputs_v<N>")
    return int(match.group(1))
