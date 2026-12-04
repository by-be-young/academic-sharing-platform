"""merge 私有事务端口：生产复用 MySQL 基线；SQLite 只初始化隔离夹具。"""
import os
import sqlite3
from contextlib import contextmanager
from pathlib import Path
from typing import Any, Iterator


class Session:
    def __init__(self, connection: Any, mysql: bool):
        self.connection, self.mysql = connection, mysql

    def execute(self, sql: str, params: tuple | list = ()) -> Any:
        cursor = self.connection.cursor()
        # 显式序列化 UTC DATETIME，避免 Python 3.12 隐式 sqlite datetime adapter。
        params = tuple(value.isoformat(sep=" ") if hasattr(value, "hour") and hasattr(value, "isoformat") else value for value in params)
        cursor.execute(sql.replace("?", "%s") if self.mysql else sql, params)
        return cursor

    def one(self, sql: str, params: tuple | list = ()) -> dict | None:
        row = self.execute(sql, params).fetchone()
        return dict(row) if row is not None else None

    def all(self, sql: str, params: tuple | list = ()) -> list[dict]:
        return [dict(row) for row in self.execute(sql, params).fetchall()]


class Database:
    """事务回滚涵盖事实/来源/审计/治理/幂等/Outbox；连接不跨线程共享。"""
    def __init__(self, path: Path | None = None, *, mysql: bool = False):
        self.mysql, self.path = mysql, path
        if not mysql and path is None:
            raise ValueError("隔离 SQLite 必须明确指定路径")

    @classmethod
    def from_env(cls) -> "Database":
        return cls(mysql=True)

    def connect(self) -> Any:
        if self.mysql:
            import pymysql
            return pymysql.connect(host=os.environ["ASP_ETL_MYSQL_HOST"], port=int(os.environ["ASP_ETL_MYSQL_PORT"]),
                                   user=os.environ["ASP_ETL_MYSQL_USER"], password=os.environ["ASP_ETL_MYSQL_PASSWORD"],
                                   database=os.environ["ASP_ETL_MYSQL_DATABASE"], charset="utf8mb4", autocommit=False,
                                   cursorclass=pymysql.cursors.DictCursor, init_command="SET time_zone = '+00:00'")
        db = sqlite3.connect(self.path, timeout=30)
        db.row_factory = sqlite3.Row
        db.execute("PRAGMA foreign_keys=ON")
        return db

    def initialize_fixture(self) -> None:
        """不生成 MySQL DDL、不修改共享数据库；只供本地合成验收。"""
        if self.mysql:
            raise ValueError("MySQL 仅使用已有基线，不自动建表")
        self.path.parent.mkdir(parents=True, exist_ok=True)
        db = self.connect()
        try:
            db.executescript(Path(__file__).with_name("sqlite.sql").read_text(encoding="utf-8"))
        finally:
            db.close()

    @contextmanager
    def transaction(self) -> Iterator[Session]:
        db = self.connect()
        session = Session(db, self.mysql)
        locked = False
        try:
            if self.mysql:
                # 缺少组合键唯一约束时串行化候选匹配与写入，覆盖“双方尚不存在”的竞争窗口。
                row = session.one("SELECT GET_LOCK('scholaris_etl_merge', 30) AS acquired")
                if not row or row["acquired"] != 1:
                    raise TimeoutError("ETL merge 锁获取失败")
                locked = True
                db.begin()
            else:
                db.execute("BEGIN IMMEDIATE")
            yield session
            db.commit()
        except BaseException:
            db.rollback()
            raise
        finally:
            if locked:
                session.execute("SELECT RELEASE_LOCK('scholaris_etl_merge')")
            db.close()
