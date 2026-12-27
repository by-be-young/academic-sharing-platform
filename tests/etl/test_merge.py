"""隔离事实库闭环：四类、去重、分流、同事务、竞争及持久化重放。"""
import json
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import pytest

from etl.clean import clean_batch, clean_record
from etl.config import load_policy
from etl.merge import Conflict, Merger, state
from etl.merge.database import Database
from etl.models import Receipt, SourceSpec


def receipt(index=1, **changes):
    return Receipt(event_id=f"event-{index}",task_id="task",shard_id=f"shard-{index}",trace_id="trace",**changes)


def count(database,table):
    with database.transaction() as db:
        return db.one("SELECT COUNT(*) AS n FROM " + table)["n"]


def test_batch_quality_accounting(etl_database, etl_sample):
    """拒绝和待治理互斥，已入库的未分类提示只计一次成功。"""
    paper, patent = etl_sample["records"][:2]
    records = [paper, {**patent, "external_id": None}, None, {"title": "", "email": "private@invalid.test"}]
    cleaned = clean_batch(records, SourceSpec.model_validate(etl_sample["source"]), formal=False)
    assert [(r.row, r.reason) for r in cleaned.rejections] == [(3, "invalid_record"), (4, "missing_title")]
    assert "private@invalid.test" not in cleaned.model_dump_json()
    result = Merger(etl_database, formal=False).apply(cleaned.records, receipt())
    assert (result.created, result.governance, result.notices, cleaned.skipped) == (1, 1, 1, 2)
    assert len(records) == cleaned.skipped + result.created + result.updated + result.unchanged + result.governance
    with etl_database.transaction() as db:
        assert {r["kind"] for r in db.all("SELECT kind FROM gov_governance_item")} == {"missing_identity", "unclassified"}


def test_four_types_and_restart(etl_database,etl_records):
    result=Merger(etl_database,formal=False).apply(etl_records,receipt())
    assert result.created==4 and result.governance==0
    for table in ["out_output","evt_outbox","out_output_author","sch_scholar","out_source_record"]:
        assert count(etl_database,table)==4
    for table in ["out_paper","out_patent","out_project","out_award"]:
        assert count(etl_database,table)==1
    replay=Merger(Database(etl_database.path),formal=False).apply(etl_records,receipt())
    assert replay.replayed and count(etl_database,"evt_outbox")==4
    assert Merger(etl_database,formal=False).apply(etl_records,receipt().model_copy(update={"event_id":"new-id"})).replayed


@pytest.mark.parametrize("stage", ["after_fact","after_outbox","before_receipt"])
def test_transaction_rollback(etl_database,etl_records,stage):
    def crash(at):
        if at==stage:
            raise OSError("synthetic crash")
    with pytest.raises(OSError):
        Merger(etl_database,formal=False,checkpoint=crash).apply(etl_records,receipt())
    for table in ["out_output","evt_outbox","evt_consumed","out_source_record","sch_scholar","sys_audit_log"]:
        assert count(etl_database,table)==0
    assert Merger(etl_database,formal=False).apply(etl_records,receipt()).created==4


def test_changed_shard_and_reused_event_rejected(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    merger.apply([etl_records[0]],receipt())
    with pytest.raises(Conflict,match="分片异内容"):
        merger.apply([etl_records[1]],receipt())
    with pytest.raises(Conflict,match="eventId"):
        merger.apply([etl_records[1]],receipt().model_copy(update={"shard_id":"other"}))


def test_update_optimistic_lock_and_source_versions(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    record=etl_records[0]
    oid=merger.apply([record],receipt()).output_ids[0]
    updated=record.model_copy(update={"source_version":2,"title":"SYNTHETIC corrected title","title_norm":"synthetic corrected title"})
    with pytest.raises(Conflict,match="乐观锁"):
        merger.apply([updated],receipt(2),expected_versions={oid:5})
    assert count(etl_database,"out_source_record")==1
    result=merger.apply([updated],receipt(2),expected_versions={oid:1})
    assert result.updated==1 and result.created==0
    with etl_database.transaction() as db:
        assert db.one("SELECT version,title FROM out_output WHERE id=?",(oid,))=={"version":2,"title":updated.title}
        event=json.loads(db.one("SELECT payload FROM evt_outbox WHERE aggregate_version=2")["payload"])
        assert event["eventType"]=="output.ingested" and event["payload"]["change"]=="updated"
    with pytest.raises(Conflict,match="旧来源版本"):
        merger.apply([record],receipt(3))
    bad=updated.model_copy(update={"citation_count":4})
    with pytest.raises(Conflict,match="同来源版本异内容"):
        merger.apply([bad],receipt(4))


def test_content_unchanged_no_event(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    record=etl_records[0]
    merger.apply([record],receipt())
    record=record.model_copy(update={"source_version":2,"snapshot_key":"new-snapshot","fetched_at":record.fetched_at.replace(day=5)})
    result=merger.apply([record],receipt(2))
    assert result.unchanged==1 and count(etl_database,"evt_outbox")==1


def test_title_fingerprint_multisource_union(etl_database,etl_records):
    record=etl_records[0].model_copy(update={"doi_norm":None,"keywords":["first"]})
    merger=Merger(etl_database,formal=False)
    oid=merger.apply([record],receipt()).output_ids[0]
    other=record.model_copy(update={"source_id":9002,"source_code":"other","external_id":"second","keywords":["first","second"]})
    result=merger.apply([other],receipt(2))
    assert result.updated==1 and result.output_ids==[oid] and count(etl_database,"out_output")==1
    assert count(etl_database,"out_output_source")==2 and count(etl_database,"out_output_author")==1
    with etl_database.transaction() as db:
        assert json.loads(db.one("SELECT keywords FROM out_paper")["keywords"])==["first","second"]
        saved=state(db,oid)
        assert len(saved["records"])==2
        before=db.one("SELECT before_value FROM sys_audit_log WHERE action='etl.merge' AND before_value<>'null'")
        assert before is not None


def test_low_confidence_governance_only(etl_database,etl_records):
    policy=load_policy()
    policy.fuzzy_match=0.99
    merger=Merger(etl_database,policy,formal=False)
    original=etl_records[0].model_copy(update={"doi_norm":None,"title":"MARTHA","title_norm":"martha"})
    merger.apply([original],receipt())
    candidate=original.model_copy(update={"external_id":"candidate","title":"MARHTA","title_norm":"marhta"})
    result=merger.apply([candidate],receipt(2))
    assert result.governance==1 and count(etl_database,"out_output")==1 and count(etl_database,"evt_outbox")==1
    assert count(etl_database,"gov_governance_item")==2
    merger.apply([candidate],receipt(3))
    assert count(etl_database,"gov_governance_item")==2
    with etl_database.transaction() as db:
        note=json.loads(db.one("SELECT decision_note FROM gov_governance_item WHERE kind='duplicate_candidate'")["decision_note"])
        assert note["reviews"][0]["score"] < policy.fuzzy_match


def test_orcid_conflict_never_automerge(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    original=etl_records[0].model_copy(deep=True)
    original.authors[0].orcid="0000-0000-0000-0001"
    merger.apply([original],receipt())
    candidate=original.model_copy(deep=True)
    candidate.external_id="other"
    candidate.authors[0].orcid="0000-0000-0000-0002"
    result=merger.apply([candidate],receipt(2))
    assert result.governance==0 and result.notices>=1
    assert count(etl_database,"out_output")==1 and count(etl_database,"sch_scholar")==2
    with etl_database.transaction() as db:
        scholar=db.one("SELECT id FROM sch_scholar WHERE orcid='0000-0000-0000-0002'")
        assert scholar is not None and db.one("SELECT id FROM sch_scholar WHERE orcid='0000-0000-0000-0001'") is not None
        assert db.one("SELECT status FROM gov_governance_item WHERE kind='scholar_candidate'")=={"status":"pending"}
        assert db.one("SELECT result FROM sys_audit_log WHERE action='etl.governance' AND result='queued' ORDER BY created_at DESC,id DESC LIMIT 1")=={"result":"queued"}
        assert count_scholar_relation(db,result.output_ids[0],scholar["id"])==1


def test_strict_title_block_keeps_exact_dedupe(etl_database,etl_records):
    policy=load_policy()
    original=etl_records[0].model_copy(update={"doi_norm":"10.1000/strict","title":"ALPHA PAPER TITLE","title_norm":"alpha paper title"})
    merger=Merger(etl_database,policy,formal=False,strict_title_block=True)
    assert merger.apply([original],receipt(1)).created==1
    other=original.model_copy(update={"external_id":"other-first","doi_norm":None,"title":"XLPHA PAPER TITLE","title_norm":"xlpha paper title"})
    result=merger.apply([other],receipt(2))
    assert result.created==1 and result.governance==0
    same=original.model_copy(update={"external_id":"same-doi"})
    updated=merger.apply([same],receipt(3))
    assert updated.created==0 and updated.updated==1


def test_strict_title_block_keeps_near_duplicate(etl_database,etl_records):
    policy=load_policy()
    title="A LONG STUDY OF QUANTUM MATERIALS AND DEVICE PHYSICS IN LAYERED SYSTEMS"
    original=etl_records[0].model_copy(update={"doi_norm":None,"title":title,"title_norm":title.lower()})
    merger=Merger(etl_database,policy,formal=False,strict_title_block=True)
    assert merger.apply([original],receipt(1)).created==1
    # 仅中间一个词轻微变化，同首字符且 4-gram 高度重叠，应仍被召回并归并。
    variant=original.model_copy(update={"external_id":"near-duplicate","title_norm":title.lower().replace("device","devices")})
    result=merger.apply([variant],receipt(2))
    assert result.created==0 and result.updated==1


@pytest.mark.parametrize("change", [{"external_id":None},{"fetched_at":None},{"output_type":"UNKNOWN"},{"title_norm":"","doi_norm":None}])
def test_missing_identity_governance(etl_database,etl_records,change):
    assert Merger(etl_database,formal=False).apply([etl_records[0].model_copy(update=change)],receipt()).governance==1
    assert count(etl_database,"out_output")==0


def test_formal_guard_empty_batch_and_unclaimed(etl_database,etl_records):
    with pytest.raises(ValueError,match="合成"):
        Merger(etl_database).apply(etl_records,receipt())
    assert Merger(etl_database,formal=False).apply([],receipt()).input==0
    result=Merger(etl_database,formal=False).apply([etl_records[0]],receipt(2))
    with etl_database.transaction() as db:
        scholar=db.one("SELECT * FROM sch_scholar")
        assert scholar["display_name"]=="甲乙"
        assert count_scholar_relation(db,result.output_ids[0],scholar["id"])==1


def count_scholar_relation(db,oid,sid):
    return db.one("SELECT COUNT(*) n FROM out_output_author WHERE output_id=? AND scholar_id=?",(oid,sid))["n"]


def test_concurrent_same_shard(etl_database,etl_records):
    with ThreadPoolExecutor(max_workers=2) as pool:
        results=list(pool.map(lambda _:Merger(etl_database,formal=False).apply(etl_records,receipt()),range(2)))
    assert sum(r.replayed for r in results)==1 and count(etl_database,"out_output")==4


def test_required_extension_fields(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    assert merger.apply([etl_records[2].model_copy(update={"authors":[]})],receipt()).governance==1
    award=etl_records[3].model_copy(deep=True)
    award.details["awardName"]=None
    assert merger.apply([award],receipt(2)).governance==1


def test_field_union_and_primary_conflict(etl_database,etl_records):
    with etl_database.transaction() as db:
        db.execute("INSERT INTO sch_field (id,code,taxonomy_version) VALUES (1,'CS','synthetic-v1')")
        db.execute("INSERT INTO sch_field (id,code,taxonomy_version) VALUES (2,'AI','synthetic-v1')")
        db.execute("INSERT INTO sch_institution (id,name,name_norm) VALUES (1,'Synthetic University','synthetic')")
    first=etl_records[0].model_copy(deep=True)
    first.fields=["CS"]
    first.primary_field="CS"
    first.authors[0].institution_ids=[1]
    first.institution_ids=[1]
    merger=Merger(etl_database,formal=False)
    merger.apply([first],receipt())
    other=first.model_copy(deep=True)
    other.source_id=9002
    other.external_id="other"
    other.fields=["AI","CS"]
    assert merger.apply([other],receipt(2)).updated==1
    assert count(etl_database,"out_output_author_institution")==1
    assert count(etl_database,"out_output_field")==2
    other.source_version=2
    other.primary_field="AI"
    assert merger.apply([other],receipt(3)).governance==1
    assert count(etl_database,"out_output_field")==2


def test_unpublished_dictionary_rolls_back(etl_database,etl_records):
    record=etl_records[0].model_copy(update={"fields":["MISSING"]})
    with pytest.raises(Conflict,match="词典"):
        Merger(etl_database,formal=False).apply([record],receipt())
    assert count(etl_database,"out_output")==0


def test_fingerprint_schema_change_refused(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    merger.apply([etl_records[0]],receipt())
    policy=load_policy()
    policy.fingerprint_fields=policy.fingerprint_fields[:-1]
    updated=etl_records[0].model_copy(update={"source_version":2})
    with pytest.raises(Conflict,match="基线版本"):
        Merger(etl_database,policy,formal=False).apply([updated],receipt(2))


def test_award_update_retains_recipients(etl_database,etl_records):
    merger=Merger(etl_database,formal=False)
    record=etl_records[3].model_copy(deep=True)
    merger.apply([record],receipt())
    record.source_version=2
    record.details["awardLevel"]="synthetic level"
    assert merger.apply([record],receipt(2)).updated==1
    assert count(etl_database,"out_award_recipient")==1


def test_principal_is_source_leader_not_array_first(etl_database,etl_records):
    from etl.models import Author
    record=etl_records[2].model_copy(deep=True)
    record.authors.insert(0,Author(original_name="壬癸",display_name="壬癸",name_norm="壬癸",author_order=2))
    Merger(etl_database,formal=False).apply([record],receipt())
    with etl_database.transaction() as db:
        assert db.one("SELECT s.display_name FROM out_project p JOIN sch_scholar s ON s.id=p.principal_id")["display_name"]=="戊己"


def test_unclassified_is_retained_and_queued(etl_database,etl_records):
    result=Merger(etl_database,formal=False).apply([etl_records[0]],receipt())
    assert result.created==1 and result.notices==1 and result.governance==0
    with etl_database.transaction() as db:
        assert db.one("SELECT kind,status FROM gov_governance_item")=={"kind":"unclassified","status":"pending"}


def test_cli_sample_twice(tmp_path):
    root=Path(__file__).parents[2]
    for replayed in [False,True]:
        run=subprocess.run([sys.executable,"-m","etl","demo","--db",str(tmp_path/"demo.sqlite3")],cwd=root,capture_output=True,text=True,encoding="utf-8",timeout=20)
        assert run.returncode==0,run.stderr
        output=json.loads(run.stdout)
        assert output["result"]["created"]==4 and output["result"]["replayed"]==replayed
        assert len(output["events"])==4 and output["synthetic"]
