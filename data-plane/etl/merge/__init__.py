"""唯一写业务库入口 data-plane/etl/merge（根 AGENTS §4、SPEC-ETL-002/003）。"""

from .outbox import (
    ConsumeDecision,
    EventConsumerIdempotencyGuard,
    OutboxPublishResult,
    OutboxPublisher,
)
from .schema_sqlite import init_sqlite_schema
from .writer import (
    MergeBatchResult,
    MergeRecordResult,
    MergeRepository,
    SimulatedDataRejectedError,
    VersionConflictError,
    merge_batch,
    merge_record,
)

__all__ = [
    "ConsumeDecision",
    "EventConsumerIdempotencyGuard",
    "MergeBatchResult",
    "MergeRecordResult",
    "MergeRepository",
    "OutboxPublishResult",
    "OutboxPublisher",
    "SimulatedDataRejectedError",
    "VersionConflictError",
    "init_sqlite_schema",
    "merge_batch",
    "merge_record",
]
