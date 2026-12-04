"""collector 私有 SQLite 日志；事务串行化跨进程领取和配额扣减。"""
import sqlite3
from contextlib import contextmanager
from pathlib import Path
from typing import Iterator


class Database:
    def __init__(self, path: Path):
        self.path = path
        path.parent.mkdir(parents=True, exist_ok=True)
        with self.transaction() as connection:
            connection.executescript("""
                CREATE TABLE IF NOT EXISTS executions (
                    task_id TEXT PRIMARY KEY, body TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS receipts (
                    event_id TEXT PRIMARY KEY, body TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS domains (
                    domain TEXT PRIMARY KEY, last_start REAL,
                    interval REAL NOT NULL, concurrency INTEGER NOT NULL);
                CREATE TABLE IF NOT EXISTS leases (
                    token TEXT PRIMARY KEY, domain TEXT NOT NULL);
            """)

    @contextmanager
    def transaction(self) -> Iterator[sqlite3.Connection]:
        connection = sqlite3.connect(self.path, timeout=30, isolation_level=None)
        try:
            connection.execute("BEGIN IMMEDIATE")
            yield connection
            connection.commit()
        except BaseException:
            connection.rollback()
            raise
        finally:
            connection.close()
