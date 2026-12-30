"""真实公开源（OpenAlex API）适配器、配置门禁、正式链路与隔离测试。"""
import copy
import json
import sqlite3
from pathlib import Path
from types import SimpleNamespace
from urllib.parse import parse_qs, urlsplit

import pytest
from pydantic import ValidationError

from bulk.real_pipeline import run_real_pipeline
from collector.scheduler.engine import Engine
from collector.scheduler.worker import Worker
from collector.sources import Source, validate_source
from collector.sources.errors import FetchFailure
from collector.sources.openalex import HttpResponse, OpenAlexSource, UrllibTransport, map_openalex_work
from collector.sources.real import load_openalex_config
from commons.config import Settings
from etl.merge import Merger
from etl.merge.database import Database
from etl.merge.registration import register_sources, validate_registration

ROOT = Path(__file__).resolve().parents[2]
REAL_CONFIG = ROOT / "data-plane" / "config" / "c2-03-openalex.json"


def _work(identifier: str, title: str, **overrides):
    """构造测试用 OpenAlex work 响应对象；仅用于离线替身传输，不作为在线结果。"""
    updated = overrides.pop("updated_date", "2026-12-17T12:00:00Z")
    publication_date = overrides.pop("publication_date", "2025-05-01")
    precision = overrides.pop("publication_date_precision", "day")
    year = int(publication_date[:4]) if len(publication_date) >= 4 and publication_date[:4].isdigit() else 2025
    domain = overrides.pop("domain", "Life Sciences")
    authors = overrides.pop("authorships", [
        {
            "author": {"display_name": "Alice Smith", "orcid": "https://orcid.org/0000-0002-1825-0097"},
            "raw_affiliation_strings": ["Example University"],
        },
        {
            "author": {"display_name": "Bob Jones"},
            "institutions": [{"display_name": "Example Lab"}],
        },
    ])
    payload = {
        "id": f"https://openalex.org/{identifier}",
        "title": title,
        "updated_date": updated,
        "created_date": updated,
        "type": "article",
        "doi": f"https://doi.org/10.1000/{identifier.lower()}",
        "cited_by_count": overrides.pop("cited_by_count", 10),
        "publication_year": year,
        "publication_date": publication_date,
        "publication_date_precision": precision,
        "primary_location": {"source": {"display_name": "Journal of Real Tests"}},
        "authorships": authors,
        "primary_topic": {"domain": {"display_name": domain}},
        "topics": [],
        "keywords": [{"display_name": "testing"}, {"display_name": "metadata"}],
        "abstract_inverted_index": {"We": [0], "study": [1], "tests.": [2]},
        "biblio": {"volume": "12", "issue": "3", "first_page": "1", "last_page": "9"},
    }
    payload.update(overrides)
    return payload


def _response(url: str, payload: dict, status: int = 200, final_url: str | None = None,
              body: bytes | None = None) -> HttpResponse:
    return HttpResponse(status, {"content-type": "application/json"},
                        body if body is not None else json.dumps(payload, ensure_ascii=False).encode("utf-8"),
                        final_url or url)


class FakeTransport:
    """可注入的离线 HTTP 替身，记录所有请求以断言域名、游标与次数。"""

    def __init__(self, handler=None, robots: str = "User-agent: *\nAllow: /\n", robots_status: int = 200):
        self.calls: list[dict] = []
        self.handler = handler
        self.robots = robots.encode("utf-8")
        self.robots_status = robots_status

    def request(self, method: str, url: str, headers, timeout: float) -> HttpResponse:
        self.calls.append({"method": method, "url": url, "headers": dict(headers), "timeout": timeout})
        parts = urlsplit(url)
        if parts.path == "/robots.txt":
            return HttpResponse(self.robots_status, {"content-type": "text/plain"}, self.robots, url)
        if parts.path == "/works" and self.handler is not None:
            return self.handler(parts, parse_qs(parts.query), self)
        return HttpResponse(404, {}, b"{}", url)


class VirtualClock:
    def __init__(self, value: float = 1797500000.0):
        self.value = value

    def __call__(self) -> float:
        return self.value

    def advance(self, seconds: float) -> None:
        self.value += max(0.0, float(seconds))


def _real_config(tmp_path: Path, *, approved: bool = True, publish_real: bool = False,
                 max_pages: int = 1, name: str = "real.json", max_response_bytes: int = 5_000_000):
    raw = json.loads(REAL_CONFIG.read_text(encoding="utf-8"))
    if approved:
        raw["source"]["permission_status"] = "approved"
    raw["publish_real"] = publish_real
    raw["api"]["max_pages"] = max_pages
    raw["api"]["max_response_bytes"] = max_response_bytes
    path = tmp_path / name
    path.write_text(json.dumps(raw, ensure_ascii=False, indent=2), encoding="utf-8")
    return load_openalex_config(path), path


def _paged_handler(pages: dict[str, tuple[list[dict], str | None]]):
    """按 cursor 返回固定分页，便于验证游标传递与终止条件。"""
    def handler(parts, query, transport):
        cursor = query.get("cursor", [""])[0]
        results, next_cursor = pages.get(cursor, ([], None))
        return _response(parts.geturl(), {
            "meta": {"count": sum(len(items) for items, _ in pages.values()), "next_cursor": next_cursor},
            "results": results,
        })
    return handler


def test_openalex_mapping_allowlist_abstract_date_precision_and_privacy():
    work = _work("W123", "A Real Metadata Title", cited_by_count=7)
    mapped = map_openalex_work(work, "openalex-works", "2026-12-18T00:00:00Z")
    assert mapped["synthetic"] is False
    assert mapped["external_id"] == "W123"
    assert mapped["source_url"] == "https://openalex.org/W123"
    assert mapped["source_version"] == 1797508800
    assert mapped["date"] == "2025-05-01"
    assert mapped["abstract"] == "We study tests."
    assert mapped["keywords"] == ["testing", "metadata"]
    assert mapped["fields"] == ["Life Sciences"]
    assert mapped["venue"] == "Journal of Real Tests"
    assert mapped["citationCount"] == 7
    assert mapped["doi"] == "https://doi.org/10.1000/w123"
    assert mapped["details"] == {"volume": "12", "issue": "3", "pages": "1-9", "citationSource": "OpenAlex"}
    assert [a["name"] for a in mapped["authors"]] == ["Alice Smith", "Bob Jones"]
    assert mapped["authors"][0]["affiliation"] == "Example University"
    assert mapped["authors"][0]["orcid"] == "0000-0002-1825-0097"
    assert mapped["authors"][1]["affiliation"] == "Example Lab"

    month = map_openalex_work(_work("W124", "Month Precision", publication_date="2024-03-15",
                                    publication_date_precision="month"), "openalex-works", "2026-12-18T00:00:00Z")
    assert month["date"] == "2024-03"
    year = map_openalex_work(_work("W125", "Year Precision", publication_date="2024-03-15",
                                   publication_date_precision="year"), "openalex-works", "2026-12-18T00:00:00Z")
    assert year["date"] == "2024"
    fallback = map_openalex_work(_work("W126", "Conservative Precision", publication_date="2024",
                                       publication_date_precision="unknown"), "openalex-works", "2026-12-18T00:00:00Z")
    assert fallback["date"] == "2024"

    private = _work("W127", "Privacy Filter", authorships=[{
        "author": {"display_name": "Alice Smith"},
        "raw_affiliation_strings": ["Contact alice@example.com or 13800138000"],
    }])
    private["abstract_inverted_index"] = {"Contact": [0], "alice@example.com": [1], "ok": [2]}
    scrubbed = map_openalex_work(private, "openalex-works", "2026-12-18T00:00:00Z")
    assert scrubbed["authors"][0]["affiliation"] is None
    assert scrubbed["abstract"] == "Contact ok"
    invalid = _work("BAD-ID", "Invalid Identity")
    assert map_openalex_work(invalid, "openalex-works", "2026-12-18T00:00:00Z") is None


def test_source_and_registration_gate_real_source_requires_explicit_approval(tmp_path):
    raw = json.loads(REAL_CONFIG.read_text(encoding="utf-8"))
    raw["api"]["incremental_filter"] = "from_updated_date"
    paid_path = tmp_path / "paid-filter.json"
    paid_path.write_text(json.dumps(raw, ensure_ascii=False), encoding="utf-8")
    with pytest.raises(ValueError, match="from_publication_date"):
        load_openalex_config(paid_path)
    config, path = _real_config(tmp_path, approved=False)
    registration = config.source.to_registration()
    reasons, interval, qps, concurrency = validate_registration(registration)
    assert any("未准入" in item for item in reasons)
    assert interval == 10.0 and qps == 0.1 and concurrency == 1
    source = config.source.to_source()
    assert source.synthetic is False and source.access_method == "http_json"
    assert validate_source(source, formal=True).eligible is False
    database = Database(tmp_path / "facts.sqlite3")
    database.initialize_fixture()
    with pytest.raises(ValueError, match="来源登记不合法"):
        register_sources(database, [registration])

    approved_config, _ = _real_config(tmp_path, approved=True, name="approved.json")
    approved = approved_config.source.to_registration()
    reasons, interval, qps, concurrency = validate_registration(approved)
    assert reasons == [] and interval == 10.0 and qps == 0.1 and concurrency == 1
    approved_source = approved_config.source.to_source()
    admission = validate_source(approved_source, formal=True)
    assert admission.eligible is True and admission.interval == 10.0 and admission.concurrency == 1
    registered = register_sources(database, [approved])
    assert registered[0]["synthetic"] is False
    assert registered[0]["access_method"] == "http_json"

    bad_access = copy.deepcopy(approved)
    bad_access["access_method"] = "synthetic"
    assert any("access_method" in item for item in validate_registration(bad_access)[0])
    bad_domain = copy.deepcopy(approved)
    bad_domain["domain"] = "api.openalex.org.invalid"
    assert any("公网域名" in item for item in validate_registration(bad_domain)[0])
    bad_ref = copy.deepcopy(approved)
    bad_ref["mock_data_ref"] = "https://example.com/mock.json"
    assert any("仓库相对路径" in item for item in validate_registration(bad_ref)[0])
    assert any("synthetic" in item and "布尔" in item
               for item in validate_registration({**approved, "synthetic": None})[0])
    with pytest.raises(ValidationError):
        Source.model_validate({**approved_source.model_dump(), "domain": "api.openalex.org.invalid"})

    raw = json.loads(path.read_text(encoding="utf-8"))
    raw.pop("synthetic")
    no_flag = tmp_path / "no-flag.json"
    no_flag.write_text(json.dumps(raw), encoding="utf-8")
    with pytest.raises(ValueError, match="synthetic=false"):
        load_openalex_config(no_flag)
    raw = json.loads(REAL_CONFIG.read_text(encoding="utf-8"))
    raw["api"]["base_url"] = "https://evil.example"
    mismatch = tmp_path / "mismatch.json"
    mismatch.write_text(json.dumps(raw), encoding="utf-8")
    with pytest.raises(ValidationError, match="域名必须与来源注册域名一致"):
        load_openalex_config(mismatch)


def test_robots_preflight_fail_closed_and_fetch_requires_preflight(tmp_path):
    config, _ = _real_config(tmp_path)
    transport = FakeTransport()
    adapter = OpenAlexSource(config, transport=transport)
    with pytest.raises(FetchFailure) as denied:
        adapter.fetch("page-0001", 0)
    assert denied.value.code == "ROBOTS_NOT_CHECKED" and denied.value.retryable is False

    disallow = FakeTransport(handler=_paged_handler({"*": ([], None)}),
                             robots="User-agent: *\nDisallow: /works\n")
    with pytest.raises(FetchFailure) as blocked:
        OpenAlexSource(config, transport=disallow).preflight()
    assert blocked.value.code == "ROBOTS_DISALLOWED" and blocked.value.retryable is False
    assert len(disallow.calls) == 1

    delayed = FakeTransport(handler=_paged_handler({"*": ([], None)}),
                            robots="User-agent: *\nAllow: /\nCrawl-delay: 60\n")
    with pytest.raises(FetchFailure) as too_slow:
        OpenAlexSource(config, transport=delayed).preflight()
    assert too_slow.value.code == "ROBOTS_CRAWL_DELAY_EXCEEDS_CONFIG"

    allowed = FakeTransport(handler=_paged_handler({"*": ([], None)}),
                            robots="User-agent: *\nAllow: /\nCrawl-delay: 10\n")
    adapter = OpenAlexSource(config, transport=allowed)
    info = adapter.preflight()
    assert info["allowed"] is True and info["crawl_delay_seconds"] == 10.0
    assert adapter.robots_info["allowed"] is True

    robots_missing = FakeTransport(handler=_paged_handler({"*": ([], None)}), robots_status=404)
    with pytest.raises(FetchFailure) as missing:
        OpenAlexSource(config, transport=robots_missing).preflight()
    assert missing.value.code == "ROBOTS_HTTP_404" and missing.value.retryable is False
    robots_busy = FakeTransport(handler=_paged_handler({"*": ([], None)}), robots_status=503)
    with pytest.raises(FetchFailure) as busy:
        OpenAlexSource(config, transport=robots_busy).preflight()
    assert busy.value.code == "ROBOTS_HTTP_503" and busy.value.retryable is True


def test_cursor_pagination_incremental_filter_and_exhausted_page_without_request(tmp_path):
    config, _ = _real_config(tmp_path, max_pages=3)
    pages = {
        "*": ([_work("W1", "First"), _work("W2", "Second")], "CUR2"),
        "CUR2": ([_work("W3", "Third"), _work("W4", "Fourth")], ""),
    }
    transport = FakeTransport(handler=_paged_handler(pages))
    adapter = OpenAlexSource(config, transport=transport, phase_filter="from_publication_date:2026-12-17")
    adapter.preflight()
    first = adapter.fetch("page-0001", 0)
    assert first.synthetic is False and len(first.records) == 2 and first.failed == 0
    checkpoint = json.loads(first.checkpoint or "{}")
    assert checkpoint["request_cursor"] == "*" and checkpoint["next_cursor"] == "CUR2"
    assert checkpoint["exhausted"] is False and checkpoint["last_external_id"] == "W2"
    second = adapter.fetch("page-0002", 0)
    assert len(second.records) == 2
    second_checkpoint = json.loads(second.checkpoint or "{}")
    assert second_checkpoint["request_cursor"] == "CUR2" and second_checkpoint["next_cursor"] is None
    assert second_checkpoint["exhausted"] is True and second_checkpoint["last_external_id"] == "W4"
    works_calls = [call for call in transport.calls if urlsplit(call["url"]).path == "/works"]
    assert len(works_calls) == 2
    third = adapter.fetch("page-0003", 0)
    assert third.records == [] and len([call for call in transport.calls if urlsplit(call["url"]).path == "/works"]) == 2
    assert json.loads(third.checkpoint or "{}")["exhausted"] is True
    for call in works_calls:
        query = parse_qs(urlsplit(call["url"]).query)
        assert query["filter"][0] == "type:article,from_publication_date:2026-12-17"
        assert query["per-page"][0] == "100"
        assert query["cursor"][0] in {"*", "CUR2"}
        assert "select" in query and "id" in query["select"][0]
        assert call["method"] == "GET" and call["headers"]["User-Agent"]
    loop_transport = FakeTransport(handler=_paged_handler({"*": ([_work("W1", "Loop")], "*")}))
    loop_adapter = OpenAlexSource(config, transport=loop_transport)
    loop_adapter.preflight()
    with pytest.raises(FetchFailure) as loop:
        loop_adapter.fetch("page-0001", 0)
    assert loop.value.code == "OPENALEX_CURSOR_LOOP" and loop.value.retryable is False


def test_http_failures_retry_classification_host_mismatch_bad_payload_and_size(tmp_path):
    config, _ = _real_config(tmp_path)
    for status, retryable in ((429, True), (503, True), (404, False), (403, False)):
        def handler(parts, query, transport, status=status):
            return _response(parts.geturl(), {}, status=status)
        adapter = OpenAlexSource(config, transport=FakeTransport(handler=handler))
        adapter.preflight()
        with pytest.raises(FetchFailure) as failure:
            adapter.fetch("page-0001", 0)
        assert failure.value.code == f"OPENALEX_HTTP_{status}" and failure.value.retryable is retryable

    def mismatch(parts, query, transport):
        return _response(parts.geturl(), {"results": [], "meta": {}}, final_url="https://evil.example/works")

    adapter = OpenAlexSource(config, transport=FakeTransport(handler=mismatch))
    adapter.preflight()
    with pytest.raises(FetchFailure) as host_error:
        adapter.fetch("page-0001", 0)
    assert host_error.value.code == "OPENALEX_HOST_MISMATCH" and host_error.value.retryable is False

    def bad_json(parts, query, transport):
        return _response(parts.geturl(), {}, body=b"{not-json", status=200)

    adapter = OpenAlexSource(config, transport=FakeTransport(handler=bad_json))
    adapter.preflight()
    with pytest.raises(FetchFailure) as invalid:
        adapter.fetch("page-0001", 0)
    assert invalid.value.code == "OPENALEX_INVALID_JSON" and invalid.value.retryable is False

    def bad_payload(parts, query, transport):
        return _response(parts.geturl(), {"results": "not-a-list", "meta": {}})

    adapter = OpenAlexSource(config, transport=FakeTransport(handler=bad_payload))
    adapter.preflight()
    with pytest.raises(FetchFailure) as payload_error:
        adapter.fetch("page-0001", 0)
    assert payload_error.value.code == "OPENALEX_BAD_PAYLOAD" and payload_error.value.retryable is False

    tiny_config, _ = _real_config(tmp_path, name="tiny.json", max_response_bytes=1024)
    def oversized(parts, query, transport):
        return _response(parts.geturl(), {}, body=b" " * 2000)

    adapter = OpenAlexSource(tiny_config, transport=FakeTransport(handler=oversized))
    adapter.preflight()
    with pytest.raises(FetchFailure) as too_large:
        adapter.fetch("page-0001", 0)
    assert too_large.value.code == "OPENALEX_RESPONSE_TOO_LARGE" and too_large.value.retryable is False

    class BrokenTransport(FakeTransport):
        def request(self, method, url, headers, timeout):
            parts = urlsplit(url)
            if parts.path == "/robots.txt":
                return HttpResponse(200, {}, b"User-agent: *\nAllow: /\n", url)
            raise OSError("network down")

    adapter = OpenAlexSource(config, transport=BrokenTransport())
    adapter.preflight()
    with pytest.raises(FetchFailure) as network:
        adapter.fetch("page-0001", 0)
    assert network.value.code == "OPENALEX_NETWORK_ERROR" and network.value.retryable is True

    def mixed(parts, query, transport):
        return _response(parts.geturl(), {
            "meta": {"count": 3, "next_cursor": None},
            "results": [_work("W1", "Good"), {"id": "bad"}, _work("W2", "Good Two")],
        })

    adapter = OpenAlexSource(config, transport=FakeTransport(handler=mixed))
    adapter.preflight()
    page = adapter.fetch("page-0001", 0)
    assert len(page.records) == 2 and page.failed == 1


def test_formal_merger_rejects_synthetic_and_publish_policy(tmp_path):
    database = Database(tmp_path / "facts.sqlite3")
    database.initialize_fixture()
    with pytest.raises(ValueError, match="互斥"):
        Merger(database, formal=True, publish_synthetic=True, publish_real=True)
    with pytest.raises(ValueError, match="正式链路"):
        Merger(database, formal=False, publish_real=True)
    merger = Merger(database, formal=True, publish_real=True)
    with pytest.raises(ValueError, match="合成记录禁止进入正式事实库"):
        merger.apply([SimpleNamespace(synthetic=True)], SimpleNamespace(task_id="t", shard_id="s", trace_id="x", event_id="e"))
    with pytest.raises(ValueError, match="合成来源禁止进入正式链路"):
        from etl.clean import clean_record
        from etl.models import SourceSpec
        synthetic_source = SourceSpec(
            source_id=1, source_code="synthetic-paper", attribution="SYN", robots_allowed=True,
            license="CC0", rate_limit=0.1, approved=True, synthetic=True,
            taxonomy_version="v1", institution_aliases={}, field_mapping={}, field_keywords={})
        clean_record({"title": "x", "synthetic": True}, synthetic_source, formal=True)


def test_worker_rejects_page_synthetic_flag_mismatch_with_real_source(tmp_path):
    config, _ = _real_config(tmp_path)
    source = config.source.to_source()
    settings = Settings(db_path=tmp_path / "execution.sqlite3", snapshot_dir=tmp_path / "snapshots",
                        max_retries=3, timeout_seconds=1800)
    clock = VirtualClock()
    engine = Engine(settings, clock=clock, jitter=lambda: 0.5)
    engine.create("real-task", source, ["page-0001"], "real-trace", source.config_version)
    class MismatchFetcher:
        def fetch(self, shard_id, failures):
            return SimpleNamespace(synthetic=True, records=[], failed=0, checkpoint="{}")
    worker = Worker(engine, source, MismatchFetcher())
    worker.step("real-task")
    task = engine.get("real-task")
    assert task.state.value == "FAILED"
    assert any("PAGE_SYNTHETIC_FLAG_MISMATCH" in str(entry.get("reason")) for entry in task.audit)


def test_real_pipeline_end_to_end_mock_transport_and_repeat_run(tmp_path):
    config, config_path = _real_config(tmp_path, approved=True, publish_real=True, max_pages=2)
    clock = VirtualClock()
    state = {"base_calls": 0, "latest": False}
    work_old = _work("W100", "First Real Work", cited_by_count=10)
    work_new = _work("W100", "First Real Work", cited_by_count=17,
                     updated_date="2026-12-18T00:00:00Z")
    work_new["authorships"][0]["raw_affiliation_strings"] = ["Example University"]
    work2 = _work("W101", "Second Real Work", domain="Physical Sciences",
                  authorships=[{"author": {"display_name": "Carol Lee"},
                                "raw_affiliation_strings": ["Privacy Contact carol@example.com"]}])
    work3 = _work("W102", "Third Real Work", domain="Health Sciences")
    work4 = _work("W103", "Incremental New Work", domain="Social Sciences",
                  updated_date="2026-12-18T01:00:00Z")

    def handler(parts, query, transport):
        cursor = query.get("cursor", [""])[0]
        filter_text = query.get("filter", [""])[0]
        if "from_publication_date:2026-12-17" in filter_text:
            state["latest"] = True
            if cursor == "*":
                return _response(parts.geturl(), {
                    "meta": {"count": 2, "next_cursor": "INC2"},
                    "results": [work_new, work4],
                })
            return _response(parts.geturl(), {"meta": {"count": 2, "next_cursor": None}, "results": []})
        if cursor == "base2":
            return _response(parts.geturl(), {"meta": {"count": 3, "next_cursor": None}, "results": [work3]})
        state["base_calls"] += 1
        if state["base_calls"] == 1:
            return _response(parts.geturl(), {}, status=503)
        first = work_new if state["latest"] else work_old
        return _response(parts.geturl(), {
            "meta": {"count": 3, "next_cursor": "base2"},
            "results": [first, work2],
        })

    transport = FakeTransport(handler=handler)
    work_dir = tmp_path / "real-work"
    report = run_real_pipeline(
        work_dir=work_dir, config_path=config_path, transport=transport,
        clock=clock, sleep=clock.advance, jitter=lambda: 0.5,
        clock_mode="virtual", transport_mode="mock")

    volume = report["data_volume"]
    assert report["synthetic"] is False
    assert volume["effective_outputs"] == 4
    assert volume["effective_outputs_by_type"] == {"paper": 4}
    assert volume["synthetic_flagged_outputs"] == 0
    assert volume["real_non_synthetic_outputs"] == 4
    assert volume["public_outputs"] == 4 and volume["non_public_outputs"] == 0
    assert volume["source_records_fetched_base"] == 3
    assert volume["source_records_fetched_incremental"] == 2
    assert volume["source_records_refetched"] == 2
    assert volume["distinct_source_refs"] == 4
    assert volume["outbox_events_total"] == 5
    assert volume["privacy_regex_hits"] == 0
    assert report["pipeline"]["phases"]["base"]["merge_created"] == 3
    assert report["pipeline"]["phases"]["incremental"]["merge_updated"] == 1
    assert report["pipeline"]["phases"]["incremental"]["merge_created"] == 1
    assert report["pipeline"]["phases"]["refetch"]["merge_created"] == 0
    assert report["pipeline"]["phases"]["refetch"]["merge_updated"] == 0
    assert report["pipeline"]["phases"]["refetch"]["merge_unchanged"] == 2
    assert report["incremental"]["refetch_idempotent"] is True
    assert report["incremental"]["refetch"]["new_outbox_events"] == 0
    assert report["incremental"]["incremental_outbox_updated"] == 1
    assert report["incremental"]["incremental_outbox_created"] == 1
    assert report["collector"]["retry_count"] >= 1
    assert report["collector"]["task_states"] == {"SUCCESS": 3}
    assert report["runtime"]["transport_mode"] == "mock"
    assert report["runtime"]["collector_clock"] == "virtual"
    assert report["index"]["index_mode"] == "offline-local-projection"
    assert report["index"]["real_elasticsearch_verified"] is False
    assert report["index"]["stats"]["documents"] == 4
    assert report["index"]["stats"]["synthetic_mock_documents"] == 0
    assert report["index"]["verify"]["verified"] is True
    assert report["policy"]["publish_real"] is True
    assert all(report["acceptance"].values()), report["acceptance"]
    title = (work_dir / "report.md").read_text(encoding="utf-8").splitlines()[0]
    assert title == "# C2-03 真实公开源（OpenAlex Works）正式链路质量报告"
    assert (work_dir / "report.json").exists()
    registration = json.loads((work_dir / "source-registration.json").read_text(encoding="utf-8"))
    assert registration["synthetic"] is False and registration["sources"][0]["synthetic"] is False
    snapshots = list((work_dir / "collector" / "snapshots").glob("*/real-*.json"))
    assert snapshots and all(json.loads(item.read_text(encoding="utf-8"))["synthetic"] is False for item in snapshots)
    assert not list((work_dir / "collector" / "snapshots").glob("*/synthetic-*.json"))
    with sqlite3.connect(work_dir / "facts.sqlite3") as connection:
        assert connection.execute("SELECT COUNT(*) FROM out_output WHERE is_public=1 AND is_simulated=0").fetchone()[0] == 4
        assert connection.execute("SELECT citation_count FROM out_paper WHERE output_id=(SELECT id FROM out_output WHERE title='First Real Work')").fetchone()[0] == 17
        assert connection.execute("SELECT COUNT(*) FROM gov_governance_item").fetchone()[0] == 0
    require_filters = [parse_qs(urlsplit(call["url"]).query).get("filter", [""])[0]
                       for call in transport.calls if urlsplit(call["url"]).path == "/works"]
    assert any("type:article" in value for value in require_filters)
    assert any("from_publication_date:2026-12-17" in value for value in require_filters)
    assert all(value.count("type:article") == 1 for value in require_filters)
    assert all(urlsplit(call["url"]).path in {"/robots.txt", "/works"} for call in transport.calls)
    assert all(urlsplit(call["url"]).hostname == "api.openalex.org" for call in transport.calls)
    assert any("per-page=100" in call["url"] for call in transport.calls)

    calls_before_second = len(transport.calls)
    second = run_real_pipeline(
        work_dir=work_dir, config_path=config_path, transport=transport,
        clock=clock, sleep=clock.advance, jitter=lambda: 0.5,
        clock_mode="virtual", transport_mode="mock")
    assert len(transport.calls) == calls_before_second
    assert second["data_volume"]["effective_outputs"] == 4
    assert second["index"]["stats"]["documents"] == 4
    assert second["acceptance"] == report["acceptance"]
    assert second["incremental"]["refetch"]["idempotent"] is True


def test_real_pipeline_publish_real_false_keeps_facts_non_public(tmp_path):
    config, config_path = _real_config(tmp_path, approved=True, publish_real=False, max_pages=1)
    work = _work("W200", "Non Public Real Work")
    transport = FakeTransport(handler=lambda parts, query, transport_obj: _response(parts.geturl(), {
        "meta": {"count": 1, "next_cursor": None}, "results": [work]}))
    clock = VirtualClock()
    work_dir = tmp_path / "non-public-work"
    report = run_real_pipeline(
        work_dir=work_dir, config_path=config_path, transport=transport,
        clock=clock, sleep=clock.advance, jitter=lambda: 0.5,
        clock_mode="virtual", transport_mode="mock")
    assert report["data_volume"]["effective_outputs"] == 1
    assert report["data_volume"]["public_outputs"] == 0
    assert report["data_volume"]["non_public_outputs"] == 1
    assert report["policy"]["publish_real"] is False
    assert report["index"]["stats"]["documents"] == 1
    assert report["index"]["stats"]["deleted_documents"] == 1
    assert report["acceptance"]["public_projection_matches_policy"] is True
    assert all(report["acceptance"].values()), report["acceptance"]
    with sqlite3.connect(work_dir / "facts.sqlite3") as connection:
        assert connection.execute("SELECT is_public,is_simulated FROM out_output").fetchone() == (0, 0)


def test_real_pipeline_default_pending_config_fails_closed_before_network(tmp_path):
    raw_transport = FakeTransport(handler=lambda parts, query, transport: _response(parts.geturl(), {
        "meta": {"count": 0, "next_cursor": None}, "results": []}))
    work_dir = tmp_path / "pending-work"
    with pytest.raises(ValueError, match="来源登记不合法"):
        run_real_pipeline(work_dir=work_dir, config_path=REAL_CONFIG, transport=raw_transport,
                          clock=VirtualClock(), sleep=lambda seconds: None, jitter=lambda: 0.5,
                          clock_mode="virtual", transport_mode="mock")
    assert raw_transport.calls == []
    assert not (work_dir / "source-registration.json").exists()


def test_urllib_transport_is_get_only():
    transport = UrllibTransport(max_bytes=1024)
    with pytest.raises(ValueError, match="GET"):
        transport.request("POST", "https://api.openalex.org/works", {}, 1.0)
