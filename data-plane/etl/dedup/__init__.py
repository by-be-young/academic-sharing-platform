"""成果两级去重模块（SPEC-ETL-002 §2.2 A/B/G）。"""

from .deduplicator import (
    DedupCluster,
    DedupResult,
    GovernanceCandidate,
    dedup,
    exact_dedup_key,
)
from .jaro_winkler import jaro_similarity, jaro_winkler

__all__ = [
    "DedupCluster",
    "DedupResult",
    "GovernanceCandidate",
    "dedup",
    "exact_dedup_key",
    "jaro_similarity",
    "jaro_winkler",
]
