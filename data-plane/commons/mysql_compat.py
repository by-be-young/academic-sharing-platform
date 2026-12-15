"""MySQL 兼容连接包装层：让 etl/merge 的 SQLite 方言仓储跑在冻结 MySQL 基线上。

背景（C1-04 GAP / C1-10 GAP-02）：writer.py 面向本地 SQLite 测试库编写，而生产
基线 V1__baseline.sql 冻结、无 AUTO_INCREMENT、部分列不存在或为生成列。本包装层
只做方言与列映射翻译，不改 writer 业务 SQL，也不改基线 DDL：

1. 占位符 ? → %s；INSERT OR IGNORE → INSERT IGNORE；
2. ON CONFLICT(cols) DO UPDATE SET …excluded.x… → ON DUPLICATE KEY UPDATE …VALUES(x)…；
3. BEGIN → start_transaction；ISO-8601(Z) 时间参数 → MySQL DATETIME(6) 字面量；
4. 基线无自增：对省略 id 的代理键表注入应用侧时间序 ID，lastrowid 返回注入值；
5. 基线缺失列写入旁路辅助表（etl_scholar_ext / etl_source_record_ext，仅隔离库建）：
   - sch_scholar.claimed / origin；
   - out_source_record.fingerprint_version / output_id；
   SELECT 时以派生表 LEFT JOIN 补回这些列，保持仓储查询语义；
6. 基线不存在且仅写入不读取的列直接丢弃（out_paper.volume/issue/pages、
   out_patent.patent_type、out_project.output_status、out_award.awarding_body）；
   out_output_author.role_key 为生成列，写入时丢弃（由 author_role 派生）；
7. sch_field 基线要求 depth：注入 depth=1（一级节点，parent_id 为空）。

辅助表 DDL 见 etl/merge/schema_mysql_aux.py，只允许在隔离测试库执行。
"""

from __future__ import annotations

import itertools
import re
import time
from typing import Any, Sequence

import mysql.connector

# 代理键表：INSERT 省略 id 时由包装层注入
_SURROGATE_ID_TABLES = {
    "sch_scholar", "sch_institution", "sch_field", "out_output",
    "out_output_author", "out_source_ref", "out_source_record",
    "gov_governance_item", "sys_audit_log",
}

# 基线不存在、仅写入不读取的列：直接丢弃
_DROP_COLUMNS: dict[str, set[str]] = {
    "out_paper": {"volume", "issue", "pages"},
    "out_patent": {"patent_type"},
    "out_project": {"output_status"},
    "out_award": {"awarding_body"},
    "out_output_author": {"role_key"},
}

# 旁路辅助表列：主插入剥离后写入 ext 表
_EXT_COLUMNS: dict[str, dict[str, str]] = {
    "sch_scholar": {"claimed": "etl_scholar_ext", "origin": "etl_scholar_ext"},
    "out_source_record": {"fingerprint_version": "etl_source_record_ext", "output_id": "etl_source_record_ext"},
}

_ISO_TS = re.compile(r"^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}:\d{2})(\.\d+)?(Z|[+-]\d{2}:\d{2})?$")
_INSERT_RE = re.compile(
    r"^\s*INSERT\s+(OR\s+IGNORE\s+)?INTO\s+(\w+)\s*\(([^)]*)\)\s*VALUES\s*\((.*?)\)\s*(ON\s+CONFLICT.*)?$",
    re.IGNORECASE | re.DOTALL,
)
_ON_CONFLICT_RE = re.compile(r"ON\s+CONFLICT\s*\([^)]*\)\s*DO\s+UPDATE\s+SET\s+(.*)$", re.IGNORECASE | re.DOTALL)

_ID_COUNTER = itertools.count(1)


def _next_id() -> int:
    """应用侧时间序 ID（毫秒*1000+序号），与 Java Ids 同量级，BIGINT UNSIGNED 安全。"""
    return int(time.time() * 1000) * 1000 + next(_ID_COUNTER) % 1000


def _split_top_level(text: str) -> list[str]:
    """按括号外的逗号切分（COALESCE(a, b) 内部逗号不切）。"""
    parts: list[str] = []
    depth = 0
    current: list[str] = []
    for ch in text:
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
        if ch == "," and depth == 0:
            parts.append("".join(current).strip())
            current = []
        else:
            current.append(ch)
    if current:
        parts.append("".join(current).strip())
    return parts


def _convert_params(params: Sequence[Any]) -> list[Any]:
    out: list[Any] = []
    for value in params:
        if isinstance(value, str):
            m = _ISO_TS.match(value)
            if m:
                frac = (m.group(3) or ".000000")[1:7].ljust(6, "0")
                value = f"{m.group(1)} {m.group(2)}.{frac}"
        out.append(value)
    return out


def _translate_on_conflict(sql: str, table: str, drop: frozenset[str] = frozenset()) -> str:
    m = _ON_CONFLICT_RE.search(sql)
    if m is None:
        return sql
    assignments = []
    for item in _split_top_level(m.group(1)):
        lhs, _, rhs = item.partition("=")
        if lhs.strip().lower() in drop:
            # 基线不存在的列：INSERT 已剥离，对应更新赋值一并剥离。
            continue
        rhs = re.sub(r"excluded\.(\w+)", r"VALUES(\1)", rhs, flags=re.IGNORECASE)
        rhs = re.sub(rf"\b{table}\.(\w+)", r"\1", rhs, flags=re.IGNORECASE)
        assignments.append(f"{lhs.strip()} = {rhs.strip()}")
    if not assignments:
        return sql[: m.start()]
    return sql[: m.start()] + "ON DUPLICATE KEY UPDATE " + ", ".join(assignments)


def _derived_sch_scholar() -> str:
    return (
        "(SELECT s.*, COALESCE(e.claimed, 0) AS claimed, COALESCE(e.origin, 'collected') AS origin "
        "FROM sch_scholar s LEFT JOIN etl_scholar_ext e ON e.scholar_id = s.id)"
    )


def _derived_source_record() -> str:
    return (
        "(SELECT b.*, e.fingerprint_version, e.output_id FROM out_source_record b "
        "LEFT JOIN etl_source_record_ext e ON e.source_id = b.source_id "
        "AND e.external_id = b.external_id AND e.record_version = b.record_version)"
    )


_ALIAS_STOP = {
    "on", "where", "set", "order", "group", "limit", "join", "left", "right",
    "inner", "outer", "cross", "using", "union", "values", "as",
}


def _substitute_select_tables(sql: str) -> str:
    """SELECT 中把差异表替换为补列派生表，保留原别名。"""
    for table, derived in (("sch_scholar", _derived_sch_scholar()), ("out_source_record", _derived_source_record())):
        pattern = re.compile(rf"\b{table}\b(\s+(?:AS\s+)?([A-Za-z_]\w*))?", re.IGNORECASE)

        def repl(m: re.Match) -> str:
            alias = m.group(2)
            if alias is not None and alias.lower() in _ALIAS_STOP:
                # 匹配到的其实是 WHERE/ORDER 等子句关键字，必须原样放回。
                return f"{derived} AS {table}{m.group(1)}"
            return f"{derived} AS {alias if alias else table}"

        sql = pattern.sub(repl, sql)
    return sql


class CompatCursor:
    """sqlite3.Cursor 风格包装：fetchone/fetchall 返回 dict 行，lastrowid 含注入 ID。"""

    def __init__(self, cursor: Any, injected_id: int | None = None) -> None:
        self._cursor = cursor
        self._injected_id = injected_id

    def fetchone(self):
        return self._cursor.fetchone()

    def fetchall(self):
        return self._cursor.fetchall()

    @property
    def lastrowid(self) -> int:
        if self._injected_id is not None:
            return self._injected_id
        return self._cursor.lastrowid

    @property
    def rowcount(self) -> int:
        return self._cursor.rowcount


class MySqlCompatConnection:
    """把 writer/outbox 的 SQLite 调用翻译到 mysql-connector 连接上。"""

    def __init__(self, conn: mysql.connector.MySQLConnection) -> None:
        self._conn = conn

    # -- sqlite3.Connection 兼容接口 --
    def execute(self, sql: str, params: Sequence[Any] = ()) -> CompatCursor:
        stripped = sql.strip().rstrip(";")
        if stripped.upper() == "BEGIN":
            # SQLite 的 BEGIN 语义：先结束既有（只读）事务再开写事务。
            if self._conn.in_transaction:
                self._conn.commit()
            self._conn.start_transaction()
            return CompatCursor(self._conn.cursor(dictionary=True))
        converted = _convert_params(list(params))
        m = _INSERT_RE.match(stripped)
        if m is not None:
            return self._execute_insert(m, converted)
        translated = stripped.replace("?", "%s")
        translated = _substitute_select_tables(translated)
        cur = self._conn.cursor(dictionary=True)
        cur.execute(translated, converted)
        return CompatCursor(cur)

    def commit(self) -> None:
        self._conn.commit()

    def rollback(self) -> None:
        self._conn.rollback()

    def close(self) -> None:
        self._conn.close()

    # -- 内部 --
    @staticmethod
    def _literal_value(text: str) -> Any:
        t = text.strip()
        if t.upper() == "NULL":
            return None
        if t.startswith("'") and t.endswith("'"):
            return t[1:-1].replace("''", "'")
        try:
            return int(t)
        except ValueError:
            try:
                return float(t)
            except ValueError:
                return t

    def _execute_insert(self, m: re.Match, params: list[Any]) -> CompatCursor:
        or_ignore = m.group(1) is not None
        table = m.group(2).lower()
        columns = [c.strip() for c in m.group(3).split(",")]
        placeholders = _split_top_level(m.group(4))
        tail = m.group(5) or ""
        if len(placeholders) != len(columns):
            raise ValueError(f"INSERT 列与值数量不一致: {table}")

        # 列 → (占位文本, 值)；字面量不消费参数
        pairs: dict[str, tuple[str, Any]] = {}
        it = iter(params)
        for col, ph in zip(columns, placeholders):
            if ph.strip() == "?":
                pairs[col] = ("?", next(it))
            else:
                pairs[col] = (ph, self._literal_value(ph))

        injected_id: int | None = None
        if table in _SURROGATE_ID_TABLES and "id" not in pairs:
            injected_id = _next_id()
            pairs = {"id": ("?", injected_id), **pairs}

        drop = _DROP_COLUMNS.get(table, set())
        ext_map = _EXT_COLUMNS.get(table, {})
        kept: dict[str, tuple[str, Any]] = {}
        ext_values: dict[str, dict[str, Any]] = {}
        for col, (ph, value) in pairs.items():
            if col in drop:
                continue
            if col in ext_map:
                ext_values.setdefault(ext_map[col], {})[col] = value
                continue
            kept[col] = (ph, value)
        if table == "sch_field" and "depth" not in kept:
            kept["depth"] = ("?", 1)

        verb = "INSERT IGNORE INTO" if or_ignore else "INSERT INTO"
        sql = f"{verb} {table} ({', '.join(kept)}) VALUES ({', '.join(ph for ph, _ in kept.values())})"
        if tail:
            sql += " " + _translate_on_conflict(tail, table, frozenset(drop | set(ext_map)))
        sql = sql.replace("?", "%s")
        exec_params = [v for ph, v in kept.values() if ph == "?"]
        cur = self._conn.cursor(dictionary=True)
        cur.execute(sql, exec_params)

        # 旁路辅助表写入（与主插入同一事务）
        if "etl_scholar_ext" in ext_values and injected_id is not None:
            ev = ext_values["etl_scholar_ext"]
            cur.execute(
                "INSERT INTO etl_scholar_ext (scholar_id, claimed, origin) VALUES (%s, %s, %s) "
                "ON DUPLICATE KEY UPDATE claimed = VALUES(claimed), origin = VALUES(origin)",
                [injected_id, ev.get("claimed", 0), ev.get("origin", "collected")],
            )
        if "etl_source_record_ext" in ext_values:
            ev = ext_values["etl_source_record_ext"]
            cur.execute(
                "INSERT INTO etl_source_record_ext (source_id, external_id, record_version, fingerprint_version, output_id) "
                "VALUES (%s, %s, %s, %s, %s) ON DUPLICATE KEY UPDATE "
                "fingerprint_version = VALUES(fingerprint_version), output_id = VALUES(output_id)",
                [pairs["source_id"][1], pairs["external_id"][1], pairs["record_version"][1],
                 ev.get("fingerprint_version"), ev.get("output_id")],
            )
        return CompatCursor(cur, injected_id)


def connect_mysql(
    host: str | None = None,
    port: int | None = None,
    database: str | None = None,
    user: str | None = None,
    password: str | None = None,
) -> MySqlCompatConnection:
    """按 ASP_DB_* 环境变量建立兼容连接（与 Java 服务同一套变量）。"""
    import os

    conn = mysql.connector.connect(
        host=host or os.environ.get("ASP_DB_HOST", "scholaris-mysql"),
        port=port or int(os.environ.get("ASP_DB_PORT", "3306")),
        database=database or os.environ.get("ASP_DB_NAME", "asp_c110_20261209"),
        user=user or os.environ.get("ASP_DB_USER", "root"),
        password=password or os.environ.get("ASP_DB_PASSWORD", "asp_root_password"),
        autocommit=False,
        connection_timeout=10,
    )
    return MySqlCompatConnection(conn)