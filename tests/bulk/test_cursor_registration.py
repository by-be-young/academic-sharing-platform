"""游标单调性、旧代际重放与来源登记校验测试。"""
import copy
import json
from pathlib import Path

import pytest

from collector.sources.catalog import load_catalog_config
from collector.sources.cursor import CursorStore
from etl.merge import Conflict
from etl.merge.database import Database
from etl.merge.registration import register_sources, validate_registration

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "data-plane" / "config" / "c2-03-synthetic-catalog.json"


def test_cursor_advances_monotonically_and_stale_generation_never_rolls_back(tmp_path):
    cursor = CursorStore(tmp_path / "cursors.sqlite3")
    assert cursor.advance("syn-paper-a", 0, "page-0001", 1, "cursor:a:g0:p1:end", "e1") is True
    assert cursor.advance("syn-paper-a", 0, "page-0002", 2, "cursor:a:g0:p2:end", "e2") is True
    assert cursor.advance("syn-paper-a", 0, "page-0001", 1, "cursor:a:g0:p1:end", "e1") is False
    before = cursor.state("syn-paper-a")
    assert before["highest_generation"] == 0 and before["last_page_id"] == "page-0002"
    assert cursor.advance("syn-paper-a", 1, "chg-0001", 1, "cursor:a:g1:chg1:end", "e3") is True
    after_incremental = cursor.state("syn-paper-a")
    assert after_incremental["highest_generation"] == 1
    assert cursor.advance("syn-paper-a", 0, "page-0003", 3, "cursor:a:g0:p3:end", "e4") is False
    assert cursor.state("syn-paper-a") == after_incremental
    outcomes = [item["outcome"] for item in cursor.history("syn-paper-a")]
    assert outcomes == ["advanced_generation", "advanced_page", "duplicate_or_stale_page",
                        "advanced_generation", "stale_generation"]
    assert len(cursor.pages("syn-paper-a")) == 3
    with pytest.raises(ValueError):
        cursor.advance("syn-paper-a", 0, "page-0004", 0, "", None)


def test_registration_validates_redlines_and_is_idempotent_with_version_guard(tmp_path):
    config = load_catalog_config(MANIFEST)
    database = Database(tmp_path / "facts.sqlite3")
    database.initialize_fixture()
    source = config.sources[0].to_registration()
    reasons, interval, qps, concurrency = validate_registration(source)
    assert reasons == [] and interval == 10.0 and qps == 0.1 and concurrency == 2
    registered = register_sources(database, [source])
    assert registered[0]["source_id"] == 9301
    assert registered[0]["license"] == source["license"]
    assert registered[0]["attribution"] == source["attribution"]
    with database.transaction() as db:
        row = db.one("SELECT * FROM col_source WHERE id=?", (9301,))
    assert row["robots_allowed"] == 1
    assert row["license"] == source["license"]
    assert row["permission_status"] == "approved"
    assert json.loads(row["validation_reasons"]) == []
    assert row["validated_at"]

    invalid = copy.deepcopy(source)
    invalid["robots_allowed"] = False
    invalid["paid"] = True
    reasons, _, _, _ = validate_registration(invalid)
    assert any("robots" in item for item in reasons)
    assert any("收费" in item for item in reasons)
    with pytest.raises(ValueError, match="来源登记不合法"):
        register_sources(database, [invalid])

    conflict = copy.deepcopy(source)
    conflict["config_version"] = "c2-03-v2"
    with pytest.raises(Conflict, match="配置版本"):
        register_sources(database, [conflict])
    with pytest.raises(ValueError, match="重复"):
        register_sources(database, [source, copy.deepcopy(source)])

    poor_rate = copy.deepcopy(source)
    poor_rate["rate_limit"] = {"request_interval_seconds": 1, "concurrency": 3}
    reasons, interval, qps, _ = validate_registration(poor_rate)
    assert any("concurrency" in item for item in reasons)
    assert interval == 10.0
    fast_delay = copy.deepcopy(source)
    fast_delay["rate_limit"] = {"request_interval_seconds": 0.5, "concurrency": 2}
    fast_delay["crawl_delay"] = 0.5
    reasons, interval, qps, concurrency = validate_registration(fast_delay)
    assert reasons == [] and interval == 2.0 and qps == 0.5 and concurrency == 2
