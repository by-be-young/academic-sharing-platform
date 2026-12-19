"""采集游标持久化：按来源/代际/分页记录最大位置，旧代际重放不回退。"""
import sqlite3
import threading
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


class CursorStore:
    """SQLite 游标表；分页位置单调递增，提供可审计的断点续采依据。"""

    def __init__(self, path: Path):
        self.path = Path(path)
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.RLock()
        self._initialize()

    def _connect(self) -> sqlite3.Connection:
        connection = sqlite3.connect(self.path, timeout=30, isolation_level=None)
        connection.row_factory = sqlite3.Row
        connection.execute("PRAGMA journal_mode=WAL")
        return connection

    def _initialize(self) -> None:
        with self._lock:
            connection = self._connect()
            try:
                connection.executescript("""
                    CREATE TABLE IF NOT EXISTS page_cursors (
                        source_code TEXT NOT NULL,
                        generation INTEGER NOT NULL,
                        page_id TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        checkpoint TEXT NOT NULL,
                        last_external_id TEXT,
                        updated_at TEXT NOT NULL,
                        PRIMARY KEY (source_code, generation, page_id)
                    );
                    CREATE TABLE IF NOT EXISTS source_cursors (
                        source_code TEXT PRIMARY KEY,
                        highest_generation INTEGER NOT NULL,
                        checkpoint TEXT NOT NULL,
                        last_page_id TEXT,
                        last_external_id TEXT,
                        updated_at TEXT NOT NULL
                    );
                    CREATE TABLE IF NOT EXISTS cursor_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        source_code TEXT NOT NULL,
                        generation INTEGER NOT NULL,
                        page_id TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        checkpoint TEXT NOT NULL,
                        outcome TEXT NOT NULL,
                        recorded_at TEXT NOT NULL
                    );
                """)
            finally:
                connection.close()

    @staticmethod
    def _now() -> str:
        return datetime.now(timezone.utc).replace(tzinfo=None).isoformat(sep=" ", timespec="microseconds")

    def load(self, source_code: str, generation: int, page_id: str) -> dict[str, Any] | None:
        with self._lock:
            connection = self._connect()
            try:
                row = connection.execute(
                    "SELECT * FROM page_cursors WHERE source_code=? AND generation=? AND page_id=?",
                    (source_code, generation, page_id)).fetchone()
                return dict(row) if row is not None else None
            finally:
                connection.close()

    def state(self, source_code: str) -> dict[str, Any] | None:
        with self._lock:
            connection = self._connect()
            try:
                row = connection.execute(
                    "SELECT * FROM source_cursors WHERE source_code=?", (source_code,)).fetchone()
                return dict(row) if row is not None else None
            finally:
                connection.close()

    def advance(self, source_code: str, generation: int, page_id: str, position: int,
                checkpoint: str, last_external_id: str | None = None) -> bool:
        """接受更高版本/代际/分页位置；同页同位置或旧代际重放只记历史不更新游标。"""
        if position < 1:
            raise ValueError("游标位置必须为正整数")
        if not checkpoint:
            raise ValueError("游标检查点不能为空")
        with self._lock:
            connection = self._connect()
            try:
                connection.execute("BEGIN IMMEDIATE")
                timestamp = self._now()
                current = connection.execute(
                    "SELECT position FROM page_cursors WHERE source_code=? AND generation=? AND page_id=?",
                    (source_code, generation, page_id)).fetchone()
                state = connection.execute(
                    "SELECT * FROM source_cursors WHERE source_code=?", (source_code,)).fetchone()
                highest = int(state["highest_generation"]) if state else -1
                accepted = False
                if current is not None and int(current["position"]) >= position:
                    outcome = "duplicate_or_stale_page"
                elif generation < highest:
                    outcome = "stale_generation"
                elif generation > highest:
                    accepted = True
                    outcome = "advanced_generation"
                elif current is None or int(current["position"]) < position:
                    accepted = True
                    outcome = "advanced_page"
                else:
                    outcome = "noop"
                if accepted:
                    connection.execute(
                        "INSERT INTO page_cursors (source_code,generation,page_id,position,checkpoint,last_external_id,updated_at) "
                        "VALUES (?,?,?,?,?,?,?) ON CONFLICT(source_code,generation,page_id) DO UPDATE SET "
                        "position=excluded.position,checkpoint=excluded.checkpoint,"
                        "last_external_id=excluded.last_external_id,updated_at=excluded.updated_at",
                        (source_code, generation, page_id, position, checkpoint, last_external_id, timestamp))
                    connection.execute(
                        "INSERT INTO source_cursors (source_code,highest_generation,checkpoint,last_page_id,last_external_id,updated_at) "
                        "VALUES (?,?,?,?,?,?) ON CONFLICT(source_code) DO UPDATE SET "
                        "highest_generation=excluded.highest_generation,checkpoint=excluded.checkpoint,"
                        "last_page_id=excluded.last_page_id,last_external_id=excluded.last_external_id,"
                        "updated_at=excluded.updated_at",
                        (source_code, generation, checkpoint, page_id, last_external_id, timestamp))
                connection.execute(
                    "INSERT INTO cursor_history (source_code,generation,page_id,position,checkpoint,outcome,recorded_at) "
                    "VALUES (?,?,?,?,?,?,?)",
                    (source_code, generation, page_id, position, checkpoint, outcome, timestamp))
                connection.execute("COMMIT")
                return accepted
            except BaseException:
                if connection.in_transaction:
                    connection.execute("ROLLBACK")
                raise
            finally:
                connection.close()

    def pages(self, source_code: str | None = None) -> list[dict[str, Any]]:
        with self._lock:
            connection = self._connect()
            try:
                if source_code is None:
                    rows = connection.execute(
                        "SELECT * FROM page_cursors ORDER BY source_code,generation,page_id").fetchall()
                else:
                    rows = connection.execute(
                        "SELECT * FROM page_cursors WHERE source_code=? ORDER BY generation,page_id",
                        (source_code,)).fetchall()
                return [dict(row) for row in rows]
            finally:
                connection.close()

    def states(self) -> list[dict[str, Any]]:
        with self._lock:
            connection = self._connect()
            try:
                return [dict(row) for row in connection.execute(
                    "SELECT * FROM source_cursors ORDER BY source_code").fetchall()]
            finally:
                connection.close()

    def history(self, source_code: str | None = None) -> list[dict[str, Any]]:
        with self._lock:
            connection = self._connect()
            try:
                if source_code is None:
                    rows = connection.execute("SELECT * FROM cursor_history ORDER BY id").fetchall()
                else:
                    rows = connection.execute(
                        "SELECT * FROM cursor_history WHERE source_code=? ORDER BY id",
                        (source_code,)).fetchall()
                return [dict(row) for row in rows]
            finally:
                connection.close()
