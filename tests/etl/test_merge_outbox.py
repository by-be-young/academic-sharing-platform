"""data-plane/etl/merge 事务写入口、版本守卫、回滚与采集联动测试（C1-04 核心验收）。"""

import json
from pathlib import Path

import pytest

from collector.ratelimit import DomainRateLimiter
from collector.replay import SyntheticShard, replay
from collector.state_machine import CollectionTask, State
from commons.config import EtlConfig
from commons.models import ChangeKind, SourceSpec
from etl.clean import clean_batch, clean_record
from etl.dedup import dedup
from etl.merge import (
    MergeRepository,
    SimulatedDataRejectedError,
    VersionConflictError,
    merge_batch,
    merge_record,
)
from etl.pipeline import run_etl_pipeline

E2E_SAMPLE = Path(__file__).resolve().parents[2] / "data" / "samples" / "collector_to_etl_e2e.json"


class _FakeClock:
    def __init__(self) -> None:
        self.now = 0.0

    def __call__(self) -> float:
        return self.now


def _source(source_id: int = 1, code: str = "openalex") -> SourceSpec:
    return SourceSpec(
        source_id=source_id,
        source_code=code,
        source_name=code,
        robots_allowed=True,
        license="CC0",
        rate_limit=1.0,
        supports_diff=True,
    )


def test_atomic_transaction_rollback_between_facts_and_outbox() -> None:
    repo = MergeRepository()
    src = _source()
    rec = clean_record(
        {
            "external_id": "tx_1",
            "output_type": "paper",
            "title": "Transactional Outbox Atomicity",
            "publish_date": "2025-04-01",
            "doi": "10.1000/tx.1",
            "source_url": "https://openalex.org/W_tx1",
            "fetched_at": "2026-12-04T00:00:00Z",
            "authors": [{"name": "王立斌", "raw_affiliation": "BUAA"}],
        },
        src,
    )
    assert rec is not None

    def _inject_failure(_conn) -> None:
        raise RuntimeError("simulated disk failure before commit")

    clusters = dedup([rec]).clusters
    with pytest.raises(RuntimeError, match="simulated disk failure"):
        merge_batch(
            repo=repo,
            clusters=clusters,
            source=src,
            task_id="t-tx",
            shard_id="s-1",
            trace_id="trace_tx_fail_01",
            on_before_commit=_inject_failure,
        )

    # 事实表与 evt_outbox 必须同事务回滚，两条均为空
    assert repo.conn.execute("SELECT COUNT(*) FROM out_output").fetchone()[0] == 0
    assert repo.conn.execute("SELECT COUNT(*) FROM evt_outbox").fetchone()[0] == 0
    assert repo.conn.execute("SELECT COUNT(*) FROM etl_shard_idempotency").fetchone()[0] == 0


def test_unchanged_replay_and_stale_version_rejected() -> None:
    repo = MergeRepository()
    src = _source()

    raw_v2 = {
        "external_id": "ver_1",
        "output_type": "paper",
        "title": "Version Guard Output",
        "publish_date": "2025-01-01",
        "doi": "10.1000/ver.1",
        "citation_count": 10,
        "source_url": "https://openalex.org/W_ver1",
        "fetched_at": "2026-12-04T01:00:00Z",
        "source_record_version": 2,
        "authors": [{"name": "Alice", "raw_affiliation": "Tsinghua University"}],
    }
    rec_v2 = clean_record(raw_v2, src)
    assert rec_v2 is not None
    res1 = merge_record(repo, rec_v2, src, task_id="t-ver", shard_id="s-1", trace_id="trace_ver_01")
    assert res1.created_count == 1
    assert len(res1.outbox_event_ids) == 1

    # 同分片重放：幂等不写新事实也不重复写 Outbox
    replay_shard = merge_record(repo, rec_v2, src, task_id="t-ver", shard_id="s-1", trace_id="trace_ver_02")
    assert replay_shard.idempotent_replay is True
    assert repo.conn.execute("SELECT COUNT(*) FROM out_output").fetchone()[0] == 1
    assert repo.conn.execute("SELECT COUNT(*) FROM evt_outbox").fetchone()[0] == 1

    # 不同分片但内容完全一致：判 UNCHANGED，不递增 version、不发事件
    rec_v2_again = clean_record({**raw_v2, "fetched_at": "2026-12-04T05:00:00Z"}, src)
    assert rec_v2_again is not None
    unchanged_res = merge_record(repo, rec_v2_again, src, task_id="t-ver", shard_id="s-2", trace_id="trace_ver_03")
    assert unchanged_res.unchanged_count == 1
    assert unchanged_res.outbox_event_ids == []
    assert repo.conn.execute("SELECT version FROM out_output").fetchone()[0] == 1

    # 旧来源版本（version=1 < stored=2）禁止覆盖新版本
    rec_stale_src = clean_record({**raw_v2, "title": "Stale Overwrite", "source_record_version": 1}, src)
    assert rec_stale_src is not None
    with pytest.raises(VersionConflictError):
        merge_record(repo, rec_stale_src, src, task_id="t-ver", shard_id="s-3", trace_id="trace_ver_04")

    # 内容变更 + 过期 expected_version=0 触发乐观锁拒绝
    rec_v3 = clean_record({**raw_v2, "citation_count": 20, "source_record_version": 3}, src)
    assert rec_v3 is not None
    with pytest.raises(VersionConflictError):
        merge_batch(
            repo=repo,
            clusters=dedup([rec_v3]).clusters,
            source=src,
            task_id="t-ver",
            shard_id="s-4",
            trace_id="trace_ver_05",
            expected_versions={"ver_1": 999},
        )
    # 正确期望版本更新成功且 version 递增至 2
    upd_res = merge_record(repo, rec_v3, src, task_id="t-ver", shard_id="s-5", trace_id="trace_ver_06")
    assert upd_res.updated_count == 1
    assert upd_res.records[0].output_version == 2


def test_low_confidence_goes_to_governance_and_merge_rollback() -> None:
    repo = MergeRepository()
    src = _source()

    raw_a = {
        "external_id": "gov_a",
        "output_type": "paper",
        "title": "neural semantic search with knowledge graph",
        "publish_date": "2024",
        "source_url": "https://s/a",
        "fetched_at": "2026-12-04T00:00:00Z",
        "authors": [{"name": "Li Ming", "raw_affiliation": "BUAA"}],
    }
    raw_b = {
        "external_id": "gov_b",
        "output_type": "paper",
        "title": "neural semantic search with knowledge basex",
        "publish_date": "2024",
        "source_url": "https://s/b",
        "fetched_at": "2026-12-04T00:00:00Z",
        "authors": [{"name": "Li Ming", "raw_affiliation": "BUAA"}],
    }
    clean_res = clean_batch([raw_a, raw_b], src)
    # 设置使相似度落入 [0.85, 0.99) 观察边界进入治理队列
    cfg = EtlConfig(fuzzy_dedup_threshold=0.99, fuzzy_review_threshold=0.85)
    dedup_res = dedup(clean_res.records, cfg)
    assert len(dedup_res.clusters) == 2
    assert any(g.kind == "fuzzy_dedup_review" for g in dedup_res.governance_candidates)

    m_res = merge_batch(
        repo=repo,
        clusters=dedup_res.clusters,
        source=src,
        task_id="t-gov",
        shard_id="s-1",
        trace_id="trace_gov_01",
        config=cfg,
        governance_candidates=dedup_res.governance_candidates,
    )
    assert m_res.created_count == 2
    assert m_res.governance_count >= 1
    gov_rows = repo.conn.execute("SELECT kind, status FROM gov_governance_item").fetchall()
    assert any(r["kind"] == "fuzzy_dedup_review" and r["status"] == "pending" for r in gov_rows)

    # 验证可回滚（SPEC-ETL-002 AC-5）
    merge_id = m_res.records[0].merge_id
    assert merge_id is not None
    assert repo.rollback_merge(merge_id, trace_id="trace_gov_rb_01") is True
    assert repo.rollback_merge(merge_id, trace_id="trace_gov_rb_01") is False
    deleted_flag = repo.conn.execute(
        "SELECT deleted FROM out_output WHERE id = ?",
        (m_res.records[0].output_id,),
    ).fetchone()[0]
    assert deleted_flag == 1
    audit_actions = [
        r["action"] for r in repo.conn.execute("SELECT action FROM sys_audit_log").fetchall()
    ]
    assert "etl.merge" in audit_actions
    assert "etl.merge.rollback" in audit_actions


def test_simulated_data_rejected_by_default() -> None:
    repo = MergeRepository()
    src = _source()
    rec = clean_record(
        {
            "external_id": "sim_1",
            "output_type": "paper",
            "title": "Simulated Record Must Not Enter Prod",
            "is_simulated": True,
            "source_url": "https://sim/1",
            "fetched_at": "2026-12-04T00:00:00Z",
        },
        src,
    )
    assert rec is not None
    with pytest.raises(SimulatedDataRejectedError):
        merge_record(repo, rec, src, task_id="t-sim", shard_id="s-1", trace_id="trace_sim_01")

    # 显式隔离测试模式允许写入且保留 is_simulated=1 标记
    iso_cfg = EtlConfig(allow_simulated=True)
    res = merge_record(repo, rec, src, task_id="t-sim", shard_id="s-1", trace_id="trace_sim_02", config=iso_cfg)
    assert res.created_count == 1
    assert repo.conn.execute("SELECT is_simulated FROM out_output").fetchone()[0] == 1


def test_collector_to_etl_end_to_end_sample() -> None:
    sample = json.loads(E2E_SAMPLE.read_text(encoding="utf-8"))
    # 1. 运行 C1-03 采集回放状态机
    task = CollectionTask(sample["task_id"])
    shards = [SyntheticShard(**s) for s in sample["shards"]]
    limiter = DomainRateLimiter(default_interval=2.0, clock=_FakeClock())
    replay_res = replay(task, shards, limiter)
    assert replay_res["state"] == State.SUCCESS.value

    # 2. 运行 C1-04 清洗 -> 去重 -> 消歧 -> 事务写库 -> Outbox 发射
    repo = MergeRepository()
    emitted_events: list[dict] = []
    src = SourceSpec(**sample["source"])
    summary = run_etl_pipeline(
        raw_records=sample["records"],
        source=src,
        repo=repo,
        task_id=sample["task_id"],
        shard_id=sample["shard_id"],
        trace_id=sample["trace_id"],
        event_sink=emitted_events.append,
    )
    assert summary.total_input == 2
    assert summary.cleaned_succeeded == 2
    assert summary.dedup_clusters == 1  # 同 DOI 两条归并为一个成果
    assert summary.merge_result.created_count == 1
    assert len(emitted_events) == 1
    evt = emitted_events[0]
    assert evt["eventType"] == "output.ingested"
    assert evt["traceId"] == sample["trace_id"]
    assert evt["payload"]["change"] == "created"
    assert evt["payload"]["outputVersion"] == 1
