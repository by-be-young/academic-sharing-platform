"""离线本地成果投影适配器：复用 OutputIndex 契约，不回写事实库。"""
import json
import logging
import re
import sqlite3
import threading
from collections import Counter
from pathlib import Path
from typing import Any

from etl.index.elasticsearch import ALIAS, EsError, INDEX_NAME, require_index, same_projection
from etl.index.facts import Projection

LOG = logging.getLogger(__name__)


class _SharedConnection:
    """持久 SQLite 连接代理：既有方法内的 ``close()`` 不真正断开，由实例串行复用。"""

    def __init__(self, connection: sqlite3.Connection):
        self._connection = connection

    def __getattr__(self, name: str) -> Any:
        return getattr(self._connection, name)

    def close(self) -> None:
        return None


class LocalElasticsearch:
    """SQLite 实现的最小 ES 子集，仅用于无 Docker/ES 环境的可重复离线验收。

    它不是 Elasticsearch，不提供分析器、分片或查询能力；报告必须标注
    ``index_mode=offline-local-projection``，不能把它描述成真实 ES 联调结果。
    """

    def __init__(self, path: Path):
        self.path = path
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.RLock()
        self._shared: _SharedConnection | None = None
        self._initialize()

    def _connect(self) -> sqlite3.Connection:
        if self._shared is None:
            connection = sqlite3.connect(self.path, timeout=30, isolation_level=None,
                                         check_same_thread=False)
            connection.row_factory = sqlite3.Row
            connection.execute("PRAGMA journal_mode=WAL")
            connection.execute("PRAGMA synchronous=NORMAL")
            self._shared = _SharedConnection(connection)
        return self._shared  # type: ignore[return-value]

    def close(self) -> None:
        """显式关闭底层连接；测试清理目录前可调用。"""
        with self._lock:
            if self._shared is not None:
                self._shared._connection.close()
                self._shared = None

    def _initialize(self) -> None:
        with self._lock:
            connection = self._connect()
            try:
                connection.executescript("""
                    CREATE TABLE IF NOT EXISTS local_indices (
                        name TEXT PRIMARY KEY, template_name TEXT, created_at TEXT NOT NULL
                    );
                    CREATE TABLE IF NOT EXISTS local_documents (
                        index_name TEXT NOT NULL, output_id TEXT NOT NULL, version INTEGER NOT NULL,
                        source TEXT NOT NULL, updated_at TEXT NOT NULL,
                        PRIMARY KEY (index_name, output_id)
                    );
                    CREATE TABLE IF NOT EXISTS local_aliases (
                        alias TEXT PRIMARY KEY, index_name TEXT NOT NULL
                    );
                    CREATE TABLE IF NOT EXISTS local_templates (
                        name TEXT PRIMARY KEY, body TEXT NOT NULL, updated_at TEXT NOT NULL
                    );
                """)
            finally:
                connection.close()

    @staticmethod
    def _timestamp() -> str:
        from datetime import datetime, timezone
        return datetime.now(timezone.utc).isoformat()

    def _index_exists(self, connection: sqlite3.Connection, index: str) -> bool:
        return connection.execute("SELECT 1 FROM local_indices WHERE name=?", (index,)).fetchone() is not None

    def active(self) -> str | None:
        with self._lock:
            connection = self._connect()
            try:
                row = connection.execute("SELECT index_name FROM local_aliases WHERE alias=?", (ALIAS,)).fetchone()
                if row is None:
                    return None
                index = row["index_name"]
                if not INDEX_NAME.fullmatch(index) or not self._index_exists(connection, index):
                    raise RuntimeError(f"{ALIAS} 必须指向唯一版本化物理索引")
                return index
            finally:
                connection.close()

    def indices(self) -> list[str]:
        with self._lock:
            connection = self._connect()
            try:
                return [row["name"] for row in connection.execute(
                    "SELECT name FROM local_indices ORDER BY name").fetchall()]
            finally:
                connection.close()

    def create(self, index: str, template_path: Path) -> None:
        """按与 ES 相同的版本递增和模板形状约束创建物理投影索引。"""
        version = require_index(index)
        template = json.loads(Path(template_path).read_text(encoding="utf-8"))
        if not isinstance(template.get("template"), dict) or not isinstance(
                template["template"].get("mappings"), dict) or not isinstance(
                template["template"]["mappings"].get("properties"), dict):
            raise ValueError("索引模板缺少 mappings.properties")
        template["template"].pop("aliases", None)
        with self._lock:
            connection = self._connect()
            try:
                connection.execute("BEGIN IMMEDIATE")
                existing = [int(match.group(1)) for row in connection.execute(
                    "SELECT name FROM local_indices WHERE name LIKE ?", (ALIAS + "_v%",)).fetchall()
                    if (match := INDEX_NAME.fullmatch(row["name"]))]
                if any(item >= version for item in existing):
                    connection.execute("ROLLBACK")
                    raise ValueError("新物理索引版本必须高于所有已建版本")
                timestamp = self._timestamp()
                connection.execute(
                    "INSERT INTO local_templates (name,body,updated_at) VALUES (?,?,?) "
                    "ON CONFLICT(name) DO UPDATE SET body=excluded.body,updated_at=excluded.updated_at",
                    (ALIAS, json.dumps(template, ensure_ascii=False, sort_keys=True), timestamp))
                connection.execute(
                    "INSERT INTO local_indices (name,template_name,created_at) VALUES (?,?,?)",
                    (index, ALIAS, timestamp))
                connection.execute("COMMIT")
            except BaseException:
                if connection.in_transaction:
                    connection.execute("ROLLBACK")
                raise
            finally:
                connection.close()

    def write(self, index: str, projection: Projection) -> None:
        """模拟外部版本：已有版本 >= 写入版本时不覆盖，绝不回退。"""
        require_index(index)
        with self._lock:
            connection = self._connect()
            try:
                connection.execute("BEGIN IMMEDIATE")
                if not self._index_exists(connection, index):
                    connection.execute("ROLLBACK")
                    raise RuntimeError(f"物理索引不存在 {index}")
                existing = connection.execute(
                    "SELECT version,source FROM local_documents WHERE index_name=? AND output_id=?",
                    (index, projection.output_id)).fetchone()
                if existing is not None and int(existing["version"]) >= projection.version:
                    if int(existing["version"]) == projection.version:
                        stored = json.loads(existing["source"])
                        if not same_projection(stored, projection.document):
                            LOG.warning("成果同版本投影内容不一致 index=%s outputId=%s version=%s",
                                        index, projection.output_id, projection.version)
                    connection.execute("ROLLBACK")
                    return
                connection.execute(
                    "INSERT INTO local_documents (index_name,output_id,version,source,updated_at) "
                    "VALUES (?,?,?,?,?) ON CONFLICT(index_name,output_id) DO UPDATE SET "
                    "version=excluded.version,source=excluded.source,updated_at=excluded.updated_at",
                    (index, projection.output_id, projection.version,
                     json.dumps(projection.document, ensure_ascii=False, sort_keys=True), self._timestamp()))
                connection.execute("COMMIT")
            except BaseException:
                if connection.in_transaction:
                    connection.execute("ROLLBACK")
                raise
            finally:
                connection.close()

    def verify(self, index: str, expected: list[Projection]) -> None:
        with self._lock:
            connection = self._connect()
            try:
                for item in expected:
                    actual = connection.execute(
                        "SELECT version,source FROM local_documents WHERE index_name=? AND output_id=?",
                        (index, item.output_id)).fetchone()
                    if actual is None or int(actual["version"]) != item.version or not same_projection(
                            json.loads(actual["source"]), item.document):
                        raise RuntimeError(
                            f"索引对账失败 index={index} outputId={item.output_id} version={item.version}")
            finally:
                connection.close()

    def verify_count(self, index: str, total: int) -> None:
        with self._lock:
            connection = self._connect()
            try:
                if not self._index_exists(connection, index):
                    raise RuntimeError(f"索引计数对账失败 index={index} expected={total} actual=不存在")
                actual = int(connection.execute(
                    "SELECT COUNT(*) AS n FROM local_documents WHERE index_name=?", (index,)).fetchone()["n"])
                if actual != total:
                    raise RuntimeError(f"索引计数对账失败 index={index} expected={total} actual={actual}")
            finally:
                connection.close()

    def route(self, previous: str | None, target: str | None) -> None:
        with self._lock:
            connection = self._connect()
            try:
                connection.execute("BEGIN IMMEDIATE")
                if previous is not None:
                    require_index(previous)
                    row = connection.execute(
                        "SELECT index_name FROM local_aliases WHERE alias=?", (ALIAS,)).fetchone()
                    if row is None or row["index_name"] != previous:
                        connection.execute("ROLLBACK")
                        raise RuntimeError("别名移除目标不存在")
                if target is not None:
                    require_index(target)
                    if not self._index_exists(connection, target):
                        connection.execute("ROLLBACK")
                        raise RuntimeError(f"别名目标物理索引不存在 {target}")
                if previous is not None:
                    connection.execute("DELETE FROM local_aliases WHERE alias=?", (ALIAS,))
                if target is not None:
                    connection.execute(
                        "INSERT INTO local_aliases (alias,index_name) VALUES (?,?) "
                        "ON CONFLICT(alias) DO UPDATE SET index_name=excluded.index_name", (ALIAS, target))
                connection.execute("COMMIT")
            except BaseException:
                if connection.in_transaction:
                    connection.execute("ROLLBACK")
                raise
            finally:
                connection.close()

    def request(self, method: str, path: str, data: Any = None) -> dict[str, Any]:
        """只为 OutputIndex.rollback 的存在性检查等读取场景提供最小 HTTP 语义子集。"""
        method = method.upper()
        if method == "GET":
            match = re.fullmatch(r"/([^/?]+)/_mapping(?:\?.*)?", path)
            if match:
                index = match.group(1)
                with self._lock:
                    connection = self._connect()
                    try:
                        if not self._index_exists(connection, index):
                            raise EsError(404, {"error": {"type": "index_not_found_exception"}})
                        row = connection.execute(
                            "SELECT body FROM local_templates WHERE name=?", (ALIAS,)).fetchone()
                        mappings = json.loads(row["body"])["template"]["mappings"] if row else {}
                        return {index: {"mappings": mappings}}
                    finally:
                        connection.close()
            match = re.fullmatch(r"/([^/?]+)/_count(?:\?.*)?", path)
            if match:
                index = match.group(1)
                with self._lock:
                    connection = self._connect()
                    try:
                        if not self._index_exists(connection, index):
                            raise EsError(404, {"error": {"type": "index_not_found_exception"}})
                        count = connection.execute(
                            "SELECT COUNT(*) AS n FROM local_documents WHERE index_name=?", (index,)).fetchone()["n"]
                        return {"count": int(count), "_shards": {"failed": 0}}
                    finally:
                        connection.close()
            match = re.fullmatch(r"/_alias/([^/?]+)", path)
            if match:
                alias = match.group(1)
                with self._lock:
                    connection = self._connect()
                    try:
                        rows = connection.execute(
                            "SELECT index_name FROM local_aliases WHERE alias=?", (alias,)).fetchall()
                        if not rows:
                            raise EsError(404, {"error": {"type": "alias_missing"}})
                        return {row["index_name"]: {"aliases": {alias: {}}} for row in rows}
                    finally:
                        connection.close()
        raise EsError(400, {"error": {"type": "unsupported_local_method", "method": method, "path": path}})

    def documents(self, index: str | None = None) -> list[dict[str, Any]]:
        target = index or self.active()
        if target is None:
            return []
        with self._lock:
            connection = self._connect()
            try:
                rows = connection.execute(
                    "SELECT output_id,version,source FROM local_documents WHERE index_name=? ORDER BY output_id",
                    (target,)).fetchall()
                return [{"output_id": row["output_id"], "version": int(row["version"]),
                         "source": json.loads(row["source"])} for row in rows]
            finally:
                connection.close()

    def stats(self, index: str | None = None) -> dict[str, Any]:
        target = index or self.active()
        documents = self.documents(target)
        sources = [item["source"] for item in documents]
        return {
            "index": target,
            "documents": len(documents),
            "deleted_documents": sum(1 for doc in sources if doc.get("is_deleted")),
            "merged_markers": sum(1 for doc in sources if doc.get("merged_into")),
            "synthetic_mock_documents": sum(1 for doc in sources if doc.get("is_mock")),
            "by_type": dict(sorted(Counter(doc.get("output_type", "unknown") for doc in sources).items())),
            "max_version": max((item["version"] for item in documents), default=0),
        }
