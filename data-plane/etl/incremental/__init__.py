"""增量变更检测与内容指纹模块（SPEC-ETL-003 R1-R3、R10、P5）。"""

from __future__ import annotations

from .fingerprint import (
    ChangeClassification,
    classify_change,
    compute_fingerprint,
    detect_removed_candidates,
    determine_event_type,
)

__all__ = [
    "ChangeClassification",
    "classify_change",
    "compute_fingerprint",
    "detect_removed_candidates",
    "determine_event_type",
]
