"""请求间隔、并发上限、同域共享及独立域名配额。"""
import subprocess
import sys

import pytest

from collector.scheduler.limiter import DomainLimiter, RateLimited


def test_same_domain_shared_and_two_inflight(engine, clock):
    first = DomainLimiter(engine.database, clock)
    second = DomainLimiter(engine.database, clock)
    token1 = first.acquire("SCHOLARIS.INVALID.", 2)
    with pytest.raises(RateLimited) as error:
        second.acquire("scholaris.invalid", 2)
    assert error.value.retry_after == 2
    clock.advance(2)
    token2 = second.acquire("scholaris.invalid", 2)
    clock.advance(2)
    with pytest.raises(RateLimited):
        first.acquire("scholaris.invalid", 2)
    first.release(token1)
    token3 = first.acquire("scholaris.invalid", 2)
    second.release(token2)
    first.release(token3)
    first.release(token3)  # 重复释放不能制造额外配额。


def test_crawl_delay_cannot_be_relaxed_by_other_tasks(engine, clock):
    limiter = DomainLimiter(engine.database, clock)
    token = limiter.acquire("scholaris.invalid", 20, 1)
    limiter.release(token)
    clock.advance(2)
    with pytest.raises(RateLimited) as error:
        limiter.acquire("scholaris.invalid", 2, 2)
    assert error.value.retry_after == 18
    assert limiter.acquire("other.invalid", 2)


@pytest.mark.parametrize("interval, concurrency", [(1, 2), (float("nan"), 2), (2, 3), (2, 0)])
def test_bad_limits_rejected(engine, interval, concurrency):
    with pytest.raises(ValueError):
        DomainLimiter(engine.database).acquire("scholaris.invalid", interval, concurrency)


def test_separate_process_uses_same_quota(engine, clock):
    limiter = DomainLimiter(engine.database, clock)
    token = limiter.acquire("scholaris.invalid", 2, 1)
    code = """
import sys
from pathlib import Path
from commons.storage import Database
from collector.scheduler.limiter import DomainLimiter, RateLimited
limiter = DomainLimiter(Database(Path(sys.argv[1])), lambda: float(sys.argv[2]))
try:
    limiter.acquire('scholaris.invalid', 2, 1)
except RateLimited:
    print('shared-limit-enforced')
else:
    raise SystemExit('quota was not shared')
"""
    process = subprocess.run([sys.executable, "-c", code, str(engine.settings.db_path), str(clock() + 10)],
                             capture_output=True, text=True, timeout=15)
    assert process.returncode == 0, process.stderr
    assert process.stdout.strip() == "shared-limit-enforced"
    limiter.release(token)
