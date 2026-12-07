"""格物志数据面 ETL 包：清洗、增量指纹、去重、消歧与唯一写入口。"""

from .clean import clean_batch, clean_record
from .dedup import DedupCluster, DedupResult, GovernanceCandidate, dedup, jaro_winkler
from .disambig import (
    DisambigDecision,
    DisambigResult,
    DivergenceReport,
    ScholarProfile,
    disambiguate,
    evaluate_divergence,
)
from .incremental import classify_change, compute_fingerprint, detect_removed_candidates
from .merge import (
    EventConsumerIdempotencyGuard,
    MergeBatchResult,
    MergeRepository,
    OutboxPublisher,
    VersionConflictError,
    merge_batch,
    merge_record,
)
from .pipeline import PipelineSummary, run_etl_pipeline

__all__ = [
    "DedupCluster",
    "DedupResult",
    "DisambigDecision",
    "DisambigResult",
    "DivergenceReport",
    "EventConsumerIdempotencyGuard",
    "GovernanceCandidate",
    "MergeBatchResult",
    "MergeRepository",
    "OutboxPublisher",
    "PipelineSummary",
    "ScholarProfile",
    "VersionConflictError",
    "classify_change",
    "clean_batch",
    "clean_record",
    "compute_fingerprint",
    "dedup",
    "detect_removed_candidates",
    "disambiguate",
    "evaluate_divergence",
    "jaro_winkler",
    "merge_batch",
    "merge_record",
    "run_etl_pipeline",
]
