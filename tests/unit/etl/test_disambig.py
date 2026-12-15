"""学者缺失特征、分数段和 ORCID 冲突；配置加载失败不静默放行。"""
import pytest

from etl.config import Policy, load_policy
from etl.disambig import disambiguate, overlap
from etl.models import Scholar


def test_orcid(policy):
    a=Scholar(name_norm="a",orcid="0000-0000-0000-0001")
    b=Scholar(name_norm="b",orcid=a.orcid)
    assert disambiguate(a,b,policy).action=="match"
    b.orcid="0000-0000-0000-0002"
    assert disambiguate(a,b,policy).action=="review"


def test_weighted_intervals(policy):
    a=Scholar(name_norm="same",institutions={1},collaborators={2},fields={"CS"})
    b=Scholar(name_norm="same",institutions={1},collaborators={3},fields={"AI"})
    d=disambiguate(a,b,policy)
    assert d.score==pytest.approx(0.60) and d.action=="review"
    b.fields={"CS"}
    b.collaborators={2}
    assert disambiguate(a,b,policy).action=="match"
    b.name_norm="xyz"
    b.fields={"OTHER"}
    b.institutions={9}
    assert disambiguate(a,b,policy).action=="new"


def test_missing_feature_renormalization(policy):
    a=Scholar(name_norm="same")
    assert disambiguate(a,a,policy).score==1
    assert overlap(set(),{1}) is None
    assert overlap({1,2},{2,3})==pytest.approx(1/3)
    assert disambiguate(Scholar(name_norm=""),Scholar(name_norm=""),policy).action=="new"


@pytest.mark.parametrize("change", [{"fuzzy_review":0.99},{"scholar_review":0.99},{"weights":{"name":1}},{"weights":{"name":0.35,"institution":0.25,"collaborator":0.25,"field":0.1}},{"fingerprint_version":"v2"}])
def test_policy_invalid(policy,change):
    with pytest.raises(ValueError):
        Policy.model_validate({**policy.model_dump(),**change})


def test_policy_missing(tmp_path):
    with pytest.raises(FileNotFoundError):
        load_policy(tmp_path/"missing.json")
