"""域名共享限速与并发的单元测试（SPEC-COLL-001 限速、SPEC-COLL-002 AC-4）。"""

import pytest

from collector.ratelimit import DomainRateLimiter, RateLimitError


class FakeClock:
    def __init__(self) -> None:
        self.now = 1000.0

    def __call__(self) -> float:
        return self.now

    def advance(self, seconds: float) -> None:
        self.now += seconds


def test_second_request_within_interval_returns_wait() -> None:
    clock = FakeClock()
    limiter = DomainRateLimiter(default_interval=10.0, clock=clock)

    assert limiter.acquire("a.example") == 0.0
    limiter.release("a.example")

    wait = limiter.acquire("a.example")
    assert wait == pytest.approx(10.0)

    clock.advance(10.0)
    assert limiter.acquire("a.example") == 0.0


def test_crawl_delay_overrides_default() -> None:
    clock = FakeClock()
    limiter = DomainRateLimiter(default_interval=10.0, clock=clock)
    limiter.configure("slow.example", crawl_delay=30.0)

    assert limiter.acquire("slow.example") == 0.0
    limiter.release("slow.example")
    assert limiter.acquire("slow.example") == pytest.approx(30.0)


def test_hard_floor_never_below_two_seconds() -> None:
    clock = FakeClock()
    limiter = DomainRateLimiter(default_interval=0.5, clock=clock)

    assert limiter.acquire("fast.example") == 0.0
    limiter.release("fast.example")
    assert limiter.acquire("fast.example") == pytest.approx(DomainRateLimiter.HARD_FLOOR)


def test_concurrency_limit_per_domain() -> None:
    clock = FakeClock()
    limiter = DomainRateLimiter(default_interval=0.0, clock=clock)

    limiter.acquire("b.example")
    clock.advance(2.0)
    limiter.acquire("b.example")
    with pytest.raises(RateLimitError):
        limiter.acquire("b.example")

    limiter.release("b.example")
    clock.advance(2.0)
    assert limiter.acquire("b.example") == 0.0


def test_domains_are_independent() -> None:
    clock = FakeClock()
    limiter = DomainRateLimiter(default_interval=10.0, clock=clock)

    assert limiter.acquire("c1.example") == 0.0
    assert limiter.acquire("c2.example") == 0.0
    limiter.release("c1.example")
    limiter.release("c2.example")

    assert limiter.acquire("c1.example") == pytest.approx(10.0)
    assert limiter.acquire("c2.example") == pytest.approx(10.0)
