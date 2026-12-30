"""C2-03 最小四类全链路：重试、游标、增量、去重、索引与重复抓取幂等。"""
import json
import sqlite3

import pytest

from bulk.pipeline import run_pipeline
from collector.sources.catalog import tiny_config
from etl.merge import Merger


def test_tiny_pipeline_end_to_end_and_repeatable(tmp_path):
    manifest = tmp_path / "manifest.json"
    manifest.write_text(tiny_config().model_dump_json(indent=2), encoding="utf-8")
    work_dir = tmp_path / "work"
    first = run_pipeline(work_dir, manifest)
    volume = first["data_volume"]
    assert volume["effective_outputs"] == 56
    assert volume["effective_outputs_by_type"] == {"award": 14, "paper": 14, "patent": 14, "project": 14}
    assert volume["source_records_fetched_base"] == 56
    assert volume["source_records_fetched_incremental"] == 24
    assert volume["source_records_refetched"] == 32
    assert volume["distinct_source_refs"] == 64
    assert volume["outbox_events_total"] == 80
    assert volume["privacy_regex_hits"] == 0
    duplicate = first["duplicate_rate"]
    assert duplicate["collection_stage"]["duplicate_source_records"] == 8
    assert duplicate["collection_stage"]["duplicate_source_record_ratio"] == round(8 / 56, 6)
    assert duplicate["collection_stage"]["fuzzy_duplicate_checks_all_merged"] is True
    assert len(duplicate["collection_stage"]["fuzzy_duplicate_checks"]) == 4
    assert duplicate["srs_residual_audit"]["sample_size"] == 56
    assert duplicate["srs_residual_audit"]["residual_duplicate_rate"] == 0.0
    assert duplicate["srs_residual_audit"]["ground_truth_note"].find("合成真值") >= 0
    assert first["completeness"]["completeness_rate"] == 1.0
    assert first["completeness"]["cells_total"] == 14 * 9 + 42 * 10
    assert first["pipeline"]["phases"]["base"]["merge_created"] == 48
    assert first["pipeline"]["phases"]["base"]["merge_updated"] == 8
    assert first["pipeline"]["phases"]["incremental"]["merge_created"] == 8
    assert first["pipeline"]["phases"]["incremental"]["merge_updated"] == 16
    assert first["pipeline"]["phases"]["refetch"]["merge_created"] == 0
    assert first["pipeline"]["phases"]["refetch"]["merge_updated"] == 0
    assert first["incremental"]["refetch"]["idempotent"] is True
    assert first["incremental"]["refetch"]["merge_unchanged"] == 32
    assert first["incremental"]["refetch"]["new_outbox_events"] == 0
    assert first["incremental"]["source_record_rows_version_ge_2"] == 16
    assert first["incremental"]["new_incremental_source_refs"] == 8
    assert first["collector"]["retry_count"] == 16
    assert first["collector"]["task_states"] == {"SUCCESS": 24}
    assert first["index"]["index_mode"] == "offline-local-projection"
    assert first["index"]["real_elasticsearch_verified"] is False
    assert first["index"]["stats"]["documents"] == 56
    assert first["index"]["stats"]["synthetic_mock_documents"] == 56
    assert first["index"]["verify"]["verified"] is True
    assert first["acceptance"]["repeated_fetch_idempotent"] is True
    assert first["acceptance"]["synthetic_markers_consistent"] is True
    assert first["acceptance"]["source_registration_complete"] is True
    assert first["acceptance"]["index_matches_facts"] is True
    assert first["acceptance"]["effective_outputs_at_least_10000"] is False
    title = (work_dir / "report.md").read_text(encoding="utf-8").splitlines()[0]
    assert title == "# C2-03 万级合成数据采集与质量报告"
    assert (work_dir / "report.json").exists()
    assert json.loads((work_dir / "duplicate-audit-sample.json").read_text(encoding="utf-8"))["samples"]
    registration = json.loads((work_dir / "source-registration.json").read_text(encoding="utf-8"))
    assert len(registration["sources"]) == 8
    assert {item["attribution"] for item in registration["sources"]}
    with sqlite3.connect(work_dir / "facts.sqlite3") as connection:
        assert connection.execute("SELECT COUNT(*) FROM gov_governance_item").fetchone()[0] == 0
        assert connection.execute("SELECT COUNT(*) FROM out_output WHERE is_public=1 AND is_simulated=1").fetchone()[0] == 56
        titles = [row[0] for row in connection.execute("SELECT title FROM out_output")]
        assert all(title.startswith("SYNTHETIC ") for title in titles)

    second = run_pipeline(work_dir, manifest)
    for key in ("effective_outputs", "total_output_rows", "source_records_fetched_base",
                "source_records_fetched_incremental", "source_records_refetched", "distinct_source_refs",
                "outbox_events_total", "etl_receipts"):
        assert second["data_volume"][key] == first["data_volume"][key]
    assert second["duplicate_rate"]["collection_stage"]["duplicate_source_records"] == 8
    assert second["completeness"]["cells_valid"] == first["completeness"]["cells_valid"]
    assert second["index"]["stats"]["documents"] == 56
    assert second["index"]["verify"]["verified"] is True
    assert second["acceptance"] == first["acceptance"]
    assert second["incremental"]["refetch"]["idempotent"] is True
    assert second["pipeline"]["phases"]["base"]["replayed_receipts"] == 16
    assert second["pipeline"]["phases"]["incremental"]["replayed_receipts"] == 16
    assert second["pipeline"]["phases"]["refetch"]["replayed_receipts"] == 8


def test_formal_merger_rejects_publish_synthetic_flag(tmp_path):
    from etl.merge.database import Database
    database = Database(tmp_path / "facts.sqlite3")
    database.initialize_fixture()
    with pytest.raises(ValueError, match="正式链路"):
        Merger(database, formal=True, publish_synthetic=True)
