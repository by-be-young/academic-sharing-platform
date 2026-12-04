"""学者消歧与人工分歧调优模块（SPEC-ETL-002 §2.2 C/E/F）。"""

from .scholar_disambig import (
    DisambigAction,
    DisambigDecision,
    DisambigEvidence,
    DisambigResult,
    DivergenceFeedback,
    DivergenceReport,
    ScholarProfile,
    disambiguate,
    evaluate_divergence,
    score_scholar_pair,
)

__all__ = [
    "DisambigAction",
    "DisambigDecision",
    "DisambigEvidence",
    "DisambigResult",
    "DivergenceFeedback",
    "DivergenceReport",
    "ScholarProfile",
    "disambiguate",
    "evaluate_divergence",
    "score_scholar_pair",
]
