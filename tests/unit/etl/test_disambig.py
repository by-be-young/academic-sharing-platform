"""学者消歧、ORCID 硬约束、未认领档案与分歧告警单元测试（SPEC-ETL-002 AC-3/4/7/8/9）。"""

from commons.config import EtlConfig
from etl.disambig import (
    DisambigAction,
    DisambigEvidence,
    DivergenceFeedback,
    ScholarProfile,
    disambiguate,
    evaluate_divergence,
)


def _profiles() -> list[ScholarProfile]:
    return [
        ScholarProfile(
            scholar_id=101,
            display_name="Zhang, Wei",
            name_norm="zhangwei",
            orcid="0000-0002-1825-0097",
            claimed=True,
            institution_ids={1001},
            institution_names={"北京航空航天大学"},
            coauthor_norms={"liming", "wanglibin"},
            field_codes={"CS_AI", "CS_DB"},
        )
    ]


def test_orcid_exact_match_and_conflict() -> None:
    profiles = _profiles()

    # ORCID 一致硬约束 -> 自动合并
    match_ev = DisambigEvidence(
        output_external_id="o1",
        display_name="W. Zhang",
        name_norm="zhangw",
        orcid="0000-0002-1825-0097",
    )
    res_match = disambiguate(profiles, [match_ev])
    assert res_match.decisions[0].action is DisambigAction.AUTO_MERGE
    assert res_match.decisions[0].matched_scholar_id == 101

    # ORCID 冲突 -> 绝不自动合并，100% 进人工队列（AC-4）
    conflict_ev = DisambigEvidence(
        output_external_id="o2",
        display_name="Zhang, Wei",
        name_norm="zhangwei",
        orcid="0000-0001-9999-8888",
        institution_ids={1001},
        coauthor_norms={"liming"},
        field_codes={"CS_AI"},
    )
    res_conflict = disambiguate(profiles, [conflict_ev])
    assert res_conflict.decisions[0].action is DisambigAction.REVIEW_QUEUE
    assert res_conflict.decisions[0].orcid_conflict is True
    assert res_conflict.governance_candidates[0].kind == "scholar_orcid_conflict"


def test_weighted_scoring_missing_features_and_thresholds() -> None:
    profiles = _profiles()

    # 同名同机构同合作者同领域（无 ORCID） -> >= 0.85 自动合并
    high_ev = DisambigEvidence(
        output_external_id="o_high",
        display_name="Zhang, Wei",
        name_norm="zhangwei",
        institution_ids={1001},
        coauthor_norms={"liming", "wanglibin"},
        field_codes={"CS_AI", "CS_DB"},
    )
    res_high = disambiguate(profiles, [high_ev])
    assert res_high.decisions[0].action is DisambigAction.AUTO_MERGE
    assert res_high.decisions[0].score >= 0.85

    # 同名不同机构但同领域（缺失合作者特征） -> 落入 [0.60, 0.85) 进人工队列，不新建档案
    mid_ev = DisambigEvidence(
        output_external_id="o_mid",
        display_name="Zhang, Wei",
        name_norm="zhangwei",
        institution_ids={1002},  # 清华大学（与北航不同）
        field_codes={"CS_AI", "CS_DB"},
    )
    res_mid = disambiguate(profiles, [mid_ev])
    assert res_mid.decisions[0].action is DisambigAction.REVIEW_QUEUE
    assert 0.60 <= res_mid.decisions[0].score < 0.85
    assert res_mid.governance_candidates[0].kind == "scholar_disambig_review"

    # 最高得分 < 0.60 -> 创建未认领学者档案，不丢弃署名（AC-9）
    low_ev = DisambigEvidence(
        output_external_id="o_low",
        display_name="陈晨",
        name_norm="陈晨",
        institution_ids={1005},
        field_codes={"PHY"},
    )
    res_low = disambiguate(profiles, [low_ev])
    assert res_low.decisions[0].action is DisambigAction.CREATE_UNCLAIMED
    assert res_low.decisions[0].matched_scholar_id is None
    assert res_low.decisions[0].score < 0.60

    # 验证阈值配置化生效（AC-7）
    relaxed = EtlConfig(disambig_auto_merge_threshold=0.65, disambig_review_threshold=0.45)
    assert disambiguate(profiles, [mid_ev], relaxed).decisions[0].action is DisambigAction.AUTO_MERGE


def test_divergence_alert_and_threshold_recommendation() -> None:
    # 分歧率超过 theta_diverge (20%) 时告警并给出建议阈值（AC-8）
    feedbacks = [
        DivergenceFeedback(score=0.72, human_is_same=True),
        DivergenceFeedback(score=0.76, human_is_same=True),
        DivergenceFeedback(score=0.80, human_is_same=True),
        DivergenceFeedback(score=0.62, human_is_same=False),
        DivergenceFeedback(score=0.91, human_is_same=True),
    ]
    report = evaluate_divergence(feedbacks, EtlConfig())
    assert report.sample_count == 5
    assert report.divergence_rate == 0.6
    assert report.alert_triggered is True
    assert report.recommended_threshold is not None
    assert report.recommended_threshold <= 0.72
    assert report.direction == "lower"
