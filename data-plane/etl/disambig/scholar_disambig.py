"""学者消歧多特征打分、未认领档案分流与阈值分歧调优（SPEC-ETL-002 §2.2 C/E/F）。"""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Sequence

from commons.config import EtlConfig
from etl.dedup.deduplicator import GovernanceCandidate
from etl.dedup.jaro_winkler import jaro_winkler


class DisambigAction(str, Enum):
    """学者消歧判定动作。"""

    AUTO_MERGE = "auto_merge"
    REVIEW_QUEUE = "review_queue"
    CREATE_UNCLAIMED = "create_unclaimed"


@dataclass
class ScholarProfile:
    """既有学者档案特征视图（对应 sch_scholar + 关联机构/合作者/领域）。"""

    scholar_id: int
    display_name: str
    name_norm: str
    orcid: str | None = None
    claimed: bool = False
    institution_ids: set[int] = field(default_factory=set)
    institution_names: set[str] = field(default_factory=set)
    coauthor_norms: set[str] = field(default_factory=set)
    field_codes: set[str] = field(default_factory=set)


@dataclass
class DisambigEvidence:
    """待消歧的作者署名证据。"""

    output_external_id: str
    display_name: str
    name_norm: str
    orcid: str | None = None
    institution_ids: set[int] = field(default_factory=set)
    institution_names: set[str] = field(default_factory=set)
    coauthor_norms: set[str] = field(default_factory=set)
    field_codes: set[str] = field(default_factory=set)


@dataclass(frozen=True)
class DisambigDecision:
    """单条作者署名的消歧决策结果。"""

    output_external_id: str
    author_name: str
    name_norm: str
    action: DisambigAction
    score: float
    matched_scholar_id: int | None
    reason: str
    orcid_conflict: bool = False


@dataclass
class DisambigResult:
    """批量学者消歧输出。"""

    decisions: list[DisambigDecision] = field(default_factory=list)
    governance_candidates: list[GovernanceCandidate] = field(default_factory=list)


@dataclass(frozen=True)
class DivergenceFeedback:
    """人工消歧工作台标注反馈条目（SPEC-ETL-002 §2.2 E）。"""

    score: float
    human_is_same: bool


@dataclass(frozen=True)
class DivergenceReport:
    """分歧统计告警与建议阈值报告，AI 不自动修改配置阈值（§2.2 E 4）。"""

    sample_count: int
    divergence_rate: float
    alert_triggered: bool
    current_threshold: float
    recommended_threshold: float | None
    direction: str


def _jaccard(a: set, b: set) -> float | None:
    if not a or not b:
        return None
    union = a | b
    return len(a & b) / len(union) if union else None


def score_scholar_pair(
    evidence: DisambigEvidence,
    profile: ScholarProfile,
    config: EtlConfig | None = None,
) -> tuple[float, str, bool]:
    """计算署名证据与学者档案的匹配得分（SPEC-ETL-002 §2.2 C / §2.3）。

    返回 (score, reason, orcid_conflict)。
    - ORCID 一致 -> 直接判定 1.0；
    - 两条非空 ORCID 不一致 -> 标记冲突，返回 0.0 并由调用方送入人工队列；
    - 缺失特征按剩余有效权重归一化，不作硬失败。
    """
    cfg = config or EtlConfig()
    if evidence.orcid and profile.orcid:
        if evidence.orcid == profile.orcid:
            return 1.0, "orcid_exact_match", False
        return 0.0, "orcid_conflict", True

    weights = cfg.disambig_weights
    weighted_sum = 0.0
    active_weight = 0.0

    # 1. 姓名归一相似度（必含特征）
    if evidence.name_norm and profile.name_norm:
        name_sim = jaro_winkler(evidence.name_norm, profile.name_norm)
        weighted_sum += weights.name * name_sim
        active_weight += weights.name

    # 2. 机构一致/名称重叠
    if evidence.institution_ids and profile.institution_ids:
        inst_score = 1.0 if (evidence.institution_ids & profile.institution_ids) else 0.0
        weighted_sum += weights.institution * inst_score
        active_weight += weights.institution
    elif evidence.institution_names and profile.institution_names:
        inst_score = 1.0 if (evidence.institution_names & profile.institution_names) else 0.0
        weighted_sum += weights.institution * inst_score
        active_weight += weights.institution

    # 3. 合作者重叠度 Jaccard
    co_jaccard = _jaccard(evidence.coauthor_norms, profile.coauthor_norms)
    if co_jaccard is not None:
        weighted_sum += weights.coauthor * co_jaccard
        active_weight += weights.coauthor

    # 4. 研究领域重叠 Jaccard（排除 UNCLASSIFIED）
    ev_fields = {f for f in evidence.field_codes if f != "UNCLASSIFIED"}
    pr_fields = {f for f in profile.field_codes if f != "UNCLASSIFIED"}
    field_jaccard = _jaccard(ev_fields, pr_fields)
    if field_jaccard is not None:
        weighted_sum += weights.field * field_jaccard
        active_weight += weights.field

    if active_weight == 0.0:
        return 0.0, "insufficient_features", False
    normalized_score = round(weighted_sum / active_weight, 4)
    return normalized_score, "weighted_features", False


def disambiguate(
    scholars: Sequence[ScholarProfile],
    evidences: Sequence[DisambigEvidence],
    config: EtlConfig | None = None,
) -> DisambigResult:
    """学者消歧纯函数（SPEC-ETL-002 §2.1 / §2.2 C/F）：

    - >= auto_merge_threshold（0.85）：自动合并到既有学者档案；
    - [review_threshold, auto_merge_threshold)（0.60~0.85）或 ORCID 冲突：进人工队列，不新建档案；
    - < review_threshold（0.60）：创建未认领学者档案，保留原始姓名与来源，不丢弃署名。
    """
    cfg = config or EtlConfig()
    result = DisambigResult()

    for ev in evidences:
        best_profile: ScholarProfile | None = None
        best_score = -1.0
        best_reason = "no_candidate"
        conflict_profile: ScholarProfile | None = None

        for prof in scholars:
            score, reason, orcid_conflict = score_scholar_pair(ev, prof, cfg)
            if orcid_conflict:
                conflict_profile = prof
                break
            if score > best_score:
                best_score = score
                best_profile = prof
                best_reason = reason

        if conflict_profile is not None:
            result.decisions.append(
                DisambigDecision(
                    output_external_id=ev.output_external_id,
                    author_name=ev.display_name,
                    name_norm=ev.name_norm,
                    action=DisambigAction.REVIEW_QUEUE,
                    score=0.0,
                    matched_scholar_id=conflict_profile.scholar_id,
                    reason="orcid_conflict",
                    orcid_conflict=True,
                )
            )
            result.governance_candidates.append(
                GovernanceCandidate(
                    kind="scholar_orcid_conflict",
                    reason="orcid_mismatch_never_auto_merge",
                    left_external_id=ev.output_external_id,
                    score=0.0,
                    detail={
                        "author_name": ev.display_name,
                        "evidence_orcid": ev.orcid,
                        "scholar_id": conflict_profile.scholar_id,
                        "profile_orcid": conflict_profile.orcid,
                    },
                )
            )
            continue

        if best_profile is not None and best_score >= cfg.disambig_auto_merge_threshold:
            result.decisions.append(
                DisambigDecision(
                    output_external_id=ev.output_external_id,
                    author_name=ev.display_name,
                    name_norm=ev.name_norm,
                    action=DisambigAction.AUTO_MERGE,
                    score=best_score,
                    matched_scholar_id=best_profile.scholar_id,
                    reason=best_reason,
                )
            )
        elif best_profile is not None and best_score >= cfg.disambig_review_threshold:
            result.decisions.append(
                DisambigDecision(
                    output_external_id=ev.output_external_id,
                    author_name=ev.display_name,
                    name_norm=ev.name_norm,
                    action=DisambigAction.REVIEW_QUEUE,
                    score=best_score,
                    matched_scholar_id=best_profile.scholar_id,
                    reason="borderline_disambig_score",
                )
            )
            result.governance_candidates.append(
                GovernanceCandidate(
                    kind="scholar_disambig_review",
                    reason="score_in_manual_review_band",
                    left_external_id=ev.output_external_id,
                    score=best_score,
                    detail={
                        "author_name": ev.display_name,
                        "candidate_scholar_id": best_profile.scholar_id,
                        "candidate_name": best_profile.display_name,
                    },
                )
            )
        else:
            # 最高得分 < 0.60：建立未认领学者档案（SPEC-ETL-002 §2.2 F）
            result.decisions.append(
                DisambigDecision(
                    output_external_id=ev.output_external_id,
                    author_name=ev.display_name,
                    name_norm=ev.name_norm,
                    action=DisambigAction.CREATE_UNCLAIMED,
                    score=max(0.0, best_score),
                    matched_scholar_id=None,
                    reason="below_review_threshold_create_unclaimed",
                )
            )

    return result


def evaluate_divergence(
    feedbacks: Sequence[DivergenceFeedback],
    config: EtlConfig | None = None,
) -> DivergenceReport:
    """分歧率统计与阈值建议算法（SPEC-ETL-002 §2.2 E）。

    分歧率超过 config.diverge_alert_threshold（默认 20%）时触发告警，
    并扫描候选切分点给出使一致率最高的建议阈值，需管理员人工确认后生效。
    """
    cfg = config or EtlConfig()
    current = cfg.disambig_auto_merge_threshold
    if not feedbacks:
        return DivergenceReport(
            sample_count=0,
            divergence_rate=0.0,
            alert_triggered=False,
            current_threshold=current,
            recommended_threshold=None,
            direction="none",
        )

    mismatches = sum(1 for fb in feedbacks if (fb.score >= current) != fb.human_is_same)
    rate = round(mismatches / len(feedbacks), 4)
    alert = rate > cfg.diverge_alert_threshold

    if not alert:
        return DivergenceReport(
            sample_count=len(feedbacks),
            divergence_rate=rate,
            alert_triggered=False,
            current_threshold=current,
            recommended_threshold=None,
            direction="keep",
        )

    candidates = sorted({round(fb.score, 4) for fb in feedbacks} | {current})
    best_thresh = current
    best_agree = -1
    for t in candidates:
        agree = sum(1 for fb in feedbacks if (fb.score >= t) == fb.human_is_same)
        if agree > best_agree or (agree == best_agree and abs(t - current) < abs(best_thresh - current)):
            best_agree = agree
            best_thresh = t

    if best_thresh > current:
        direction = "raise"
    elif best_thresh < current:
        direction = "lower"
    else:
        direction = "keep"

    return DivergenceReport(
        sample_count=len(feedbacks),
        divergence_rate=rate,
        alert_triggered=True,
        current_threshold=current,
        recommended_threshold=best_thresh,
        direction=direction,
    )
