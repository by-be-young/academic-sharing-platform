"""端到端 ETL 编排管线：clean -> dedup -> disambig -> merge -> outbox。"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any, Callable, Iterable

from commons.config import EtlConfig
from commons.models import RawRecord, SourceSpec
from etl.clean.dictionaries import FieldTaxonomyDict, InstitutionDict
from etl.clean.normalizer import clean_batch
from etl.dedup.deduplicator import dedup
from etl.merge.outbox import OutboxPublishResult, OutboxPublisher
from etl.merge.writer import MergeBatchResult, MergeRepository, merge_batch


@dataclass
class PipelineSummary:
    """单次分片 ETL 执行汇总（SPEC-ETL-003 AC-9 计数自洽）。"""

    total_input: int
    cleaned_succeeded: int
    cleaned_skipped: int
    cleaned_rejected: int
    dedup_clusters: int
    merge_result: MergeBatchResult
    outbox_result: OutboxPublishResult | None = None
    warnings: list[str] = field(default_factory=list)


def run_etl_pipeline(
    raw_records: Iterable[RawRecord | dict[str, Any] | None],
    source: SourceSpec,
    repo: MergeRepository,
    task_id: str,
    shard_id: str,
    trace_id: str,
    attempt: int = 1,
    config: EtlConfig | None = None,
    inst_dict: InstitutionDict | None = None,
    taxonomy_dict: FieldTaxonomyDict | None = None,
    event_sink: Callable[[dict[str, Any]], None] | None = None,
) -> PipelineSummary:
    """执行清洗、去重、归并写库与 Outbox 事件发射的完整链路。"""
    cfg = config or EtlConfig()
    clean_res = clean_batch(raw_records, source, cfg, inst_dict, taxonomy_dict)
    dedup_res = dedup(clean_res.records, cfg)
    m_res = merge_batch(
        repo=repo,
        clusters=dedup_res.clusters,
        source=source,
        task_id=task_id,
        shard_id=shard_id,
        trace_id=trace_id,
        attempt=attempt,
        config=cfg,
        governance_candidates=dedup_res.governance_candidates,
    )
    outbox_res: OutboxPublishResult | None = None
    if event_sink is not None:
        publisher = OutboxPublisher(repo.conn, cfg)
        outbox_res = publisher.publish_pending(event_sink)

    return PipelineSummary(
        total_input=clean_res.total,
        cleaned_succeeded=clean_res.succeeded,
        cleaned_skipped=clean_res.skipped,
        cleaned_rejected=clean_res.rejected,
        dedup_clusters=len(dedup_res.clusters),
        merge_result=m_res,
        outbox_result=outbox_res,
        warnings=list(clean_res.warnings),
    )
