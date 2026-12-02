"""按域名共享的限速器（SPEC-COLL-001 限速与并发、SPEC-COLL-002 §2.2 C）。

规则：单域名 ≤ 1 req/s、并发 ≤ 2，`Crawl-delay` 更严时取更严者；同域多任务共享配额，
因此限速状态按域名保存，不按进程或任务各自计数。
"""

from __future__ import annotations

import time
from dataclasses import dataclass
from typing import Callable, Dict


class RateLimitError(RuntimeError):
    """并发配额已满。"""


@dataclass
class _DomainState:
    interval: float
    concurrency: int = 2
    in_flight: int = 0
    last_start: float = float("-inf")


class DomainRateLimiter:
    """域名级令牌与并发控制；时钟可注入，便于测试不 sleep。"""

    HARD_FLOOR = 2.0  # 请求间隔硬下限（秒）

    def __init__(
        self,
        default_interval: float = 10.0,
        max_concurrency: int = 2,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self.default_interval = max(default_interval, self.HARD_FLOOR)
        self.max_concurrency = max_concurrency
        self.clock = clock
        self._domains: Dict[str, _DomainState] = {}

    def configure(
        self,
        domain: str,
        interval: float | None = None,
        crawl_delay: float | None = None,
        concurrency: int | None = None,
    ) -> None:
        """登记域名参数；显式 crawl_delay 与默认间隔取更严者。"""
        candidates = [self.default_interval]
        if interval is not None:
            candidates.append(interval)
        if crawl_delay is not None:
            candidates.append(crawl_delay)
        effective = max(max(candidates), self.HARD_FLOOR)
        state = self._domains.setdefault(domain, _DomainState(interval=effective))
        state.interval = effective
        state.concurrency = min(concurrency or state.concurrency, self.max_concurrency)

    def _state(self, domain: str) -> _DomainState:
        return self._domains.setdefault(domain, _DomainState(interval=self.default_interval))

    def reserve(self, domain: str) -> float:
        """返回需等待的秒数；0 表示可立即发起请求（不占用并发配额）。"""
        state = self._state(domain)
        elapsed = self.clock() - state.last_start
        return max(0.0, state.interval - elapsed)

    def acquire(self, domain: str) -> float:
        """占用一次请求配额；返回 0 表示已占用，>0 表示应等待该秒数后重试。"""
        state = self._state(domain)
        if state.in_flight >= state.concurrency:
            raise RateLimitError(f"{domain} 并发已达上限 {state.concurrency}")
        wait = self.reserve(domain)
        if wait > 0:
            return wait
        state.in_flight += 1
        state.last_start = self.clock()
        return 0.0

    def release(self, domain: str) -> None:
        state = self._state(domain)
        state.in_flight = max(0, state.in_flight - 1)

    def in_flight(self, domain: str) -> int:
        return self._state(domain).in_flight
