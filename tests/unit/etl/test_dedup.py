"""确定性去重、JW 边界与内容指纹的独立验收用例。"""
import pytest

from etl.dedup import compare, content_fingerprint, exact_key, jaro_winkler
from etl.models import Author


@pytest.mark.parametrize("a,b,score", [("MARTHA","MARHTA",0.9611111111),("DIXON","DICKSONX",0.8133333333),("abc","xyz",0),("","",1),("a","",0),("a","a",1)])
def test_jw_reference(a,b,score):
    assert jaro_winkler(a,b) == pytest.approx(score)


def test_key_priority(record):
    same=record.model_copy(deep=True)
    same.title_norm="different"
    assert exact_key(record)==exact_key(same)
    record.doi_norm=None
    same.doi_norm=None
    record.patent_no=same.patent_no="CN1234567A"
    assert exact_key(record)==exact_key(same)
    record.patent_no=None
    same.patent_no=None
    same.title_norm=record.title_norm
    assert exact_key(record)==exact_key(same)
    same.related_year=None
    assert exact_key(same) is None
    same.related_year=2026
    same.authors[0].author_order=None
    assert exact_key(same) is None


def test_content_fingerprint(record, policy):
    initial=content_fingerprint(record,policy)
    changed=record.model_copy(deep=True)
    changed.source_version=2
    changed.fetched_at=changed.fetched_at.replace(day=5)
    changed.snapshot_key="changed-runtime"
    assert content_fingerprint(changed,policy)==initial and len(initial)==64
    changed.citation_count=9
    assert content_fingerprint(changed,policy)!=initial
    changed.fields=["AI","CS"]
    first=content_fingerprint(changed,policy)
    changed.fields.reverse()
    assert content_fingerprint(changed,policy)==first
    policy.fingerprint_fields.append("fetched_at")
    with pytest.raises(ValueError, match="运行时"):
        content_fingerprint(record,policy)


def test_comparison_boundaries(record,policy):
    left=record.model_copy(update={"doi_norm":None,"title_norm":"MARTHA","related_year":2026})
    right=left.model_copy(update={"title_norm":"MARHTA","related_year":2025})
    assert compare(left,right,policy).action=="match"
    policy.fuzzy_match=0.99
    assert compare(left,right,policy).action=="review"
    right.related_year=2024
    assert compare(left,right,policy).action=="new"
    right.related_year=None
    assert compare(left,right,policy).action=="review"
    right.title_norm=""
    assert compare(left,right,policy).action=="review"
    right.output_type="award"
    assert compare(left,right,policy).action=="new"


def test_identifier_conflict_and_exact(record,policy):
    right=record.model_copy(deep=True)
    assert compare(record,right,policy).reason=="exact_identifier"
    right.doi_norm="10.9999/another"
    assert compare(record,right,policy).action=="review"
    right.title_norm="xyz"
    assert compare(record,right,policy).action=="new"
    record.doi_norm=right.doi_norm=None
    right.title_norm=record.title_norm
    assert compare(record,right,policy).reason=="exact_title_year_author"


def test_unknown_year_and_unrelated(record,policy):
    left=record.model_copy(update={"doi_norm":None,"related_year":None,"title_norm":"abc"})
    right=left.model_copy(update={"title_norm":"xyz"})
    assert compare(left,right,policy).action=="new"


def test_author_position_changes_hash(record,policy):
    record.authors.append(Author(original_name="丙丁",display_name="丙丁",name_norm="丙丁",author_order=2))
    initial=content_fingerprint(record,policy)
    record.authors[0].author_order=2
    record.authors[1].author_order=1
    assert content_fingerprint(record,policy)!=initial
