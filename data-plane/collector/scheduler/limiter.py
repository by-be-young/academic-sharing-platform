"""按规范最严间隔限速；SQLite 原子租约供同机多进程共享。"""
import time
from collections.abc import Callable
from uuid import uuid4

from commons.storage import Database


class RateLimited(RuntimeError):
    def __init__(self, retry_after: float):
        super().__init__("同域配额不足")
        self.retry_after = retry_after


class DomainLimiter:
    def __init__(self, database: Database, clock: Callable[[], float] = time.time):
        self.database = database
        self.clock = clock

    def acquire(self, domain: str, interval: float, concurrency: int = 2) -> str:
        """所有任务和进程必须指向同一数据库；更严配额不会被其他任务放宽。"""
        if not 1 <= concurrency <= 2 or not 2 <= interval < float("inf"):
            raise ValueError("限速越过规范下限")
        domain = domain.lower().rstrip(".")
        with self.database.transaction() as db:
            db.execute("""INSERT INTO domains VALUES (?, NULL, ?, ?)
                ON CONFLICT(domain) DO UPDATE SET
                interval=MAX(interval, excluded.interval),
                concurrency=MIN(concurrency, excluded.concurrency)""", (domain, interval, concurrency))
            last, effective, limit = db.execute(
                "SELECT last_start, interval, concurrency FROM domains WHERE domain=?", (domain,)
            ).fetchone()
            active = db.execute("SELECT COUNT(*) FROM leases WHERE domain=?", (domain,)).fetchone()[0]
            now = self.clock()
            delay = max(0, (last + effective - now) if last is not None else 0)
            if active >= limit or delay > 0:
                # 提交更严注册参数，再向调用方返回配额不足。
                token = None
            else:
                token = uuid4().hex
                db.execute("INSERT INTO leases VALUES (?, ?)", (token, domain))
                db.execute("UPDATE domains SET last_start=? WHERE domain=?", (now, domain))
        if token is None:
            raise RateLimited(max(delay, 0.1))
        return token

    def release(self, token: str) -> None:
        with self.database.transaction() as db:
            db.execute("DELETE FROM leases WHERE token=?", (token,))
