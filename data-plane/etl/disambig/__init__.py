"""ETL-002 C/F：特征缺失归一权重，ORCID 冲突和边界评分进入人工。"""
from etl.config import Policy
from etl.dedup import jaro_winkler
from etl.models import Decision, Scholar


def overlap(left: set | None, right: set | None) -> float | None:
    if not left or not right:
        return None
    return len(left & right) / len(left | right)


def disambiguate(left: Scholar, right: Scholar, policy: Policy) -> Decision:
    """只返回可解释决策；档案及治理队列统一由 merge 持久化。"""
    if left.orcid and right.orcid:
        return Decision(action="match" if left.orcid == right.orcid else "review", score=1 if left.orcid == right.orcid else None,
                        reason="orcid_same" if left.orcid == right.orcid else "orcid_conflict")
    features = {
        "name": jaro_winkler(left.name_norm, right.name_norm) if left.name_norm and right.name_norm else None,
        "institution": overlap(left.institutions, right.institutions),
        "collaborator": overlap(left.collaborators, right.collaborators),
        "field": overlap(left.fields, right.fields),
    }
    weight = sum(policy.weights[k] for k, v in features.items() if v is not None)
    score = sum(v * policy.weights[k] for k, v in features.items() if v is not None) / weight if weight else 0
    return Decision(action="match" if score >= policy.scholar_match else "review" if score >= policy.scholar_review else "new",
                    score=score, reason="weighted_available_features:" + ",".join(k for k, v in features.items() if v is not None))
