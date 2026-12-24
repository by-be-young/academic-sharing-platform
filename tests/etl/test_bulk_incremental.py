"""C2-03 真实隔离事务/重启恢复与候选优化的反例验证。"""
import json
import random
from pathlib import Path

import pytest

from collector.bulk import prepare, record
from collector.sources import validate_source
from etl.clean import clean_batch
from etl.config import load_policy
from etl.dedup import compare, content_fingerprint
from etl.incremental.pipeline import run
from etl.incremental.report import report
from etl.merge import Conflict, Merger
from etl.merge.candidates import Candidates, possible
from etl.merge.database import Database
from etl.merge.synthetic import register
from etl.models import Receipt
from etl.index.facts import Projection
from etl.incremental.local_index import LocalIndex


def test_four_types_cross_task_repeat_updates_and_report_recalculation(tmp_path):
    root = tmp_path/'synthetic-bulk'
    first = run(root, per_type=12, page_size=5)
    assert first['total'] == 48
    assert first['byType'] == {kind: 12 for kind in ('paper', 'patent', 'project', 'award')}
    assert first['phases']['repeat']['unchanged'] == 48
    assert first['phases']['repeat']['created'] == 0
    assert first['phases']['incremental']['updated'] == 4
    assert first['versions'] == {'1': 44, '2': 4}
    assert first['provenanceMissing'] == first['pendingOutbox'] == first['governance'] == 0
    assert first['outbox'] == 52
    assert first['completeness']['presentSlots'] == 300
    assert first['completeness']['missingByField']['abstract'] == 36
    assert first['simulated'] == 48
    assert report(root) == first
    assert run(root, per_type=12, page_size=5) == first
    assert sum(task['retries'] for task in first['tasks']) == 8
    registry = prepare(root, 12, 5)
    assert all(not validate_source(source, formal=True).eligible for source in registry.sources)
    receipts = [json.loads(line) for line in (root/'synthetic-receipts.jsonl').read_text(encoding='utf-8').splitlines()]
    assert any(item['eventType'] == 'collection.task.failed' for item in receipts)


@pytest.mark.parametrize('failure_stage', ['after_merge', 'after_index', 'before_checkpoint'])
def test_resume_does_not_advance_cursor_or_duplicate_facts(tmp_path, failure_stage):
    root = tmp_path/'synthetic-resume'
    def crash(stage):
        if stage == failure_stage:
            raise OSError('synthetic process interruption')
    with pytest.raises(OSError):
        run(root, per_type=2, page_size=1, checkpoint=crash)
    assert not (root/'etl-checkpoints.json').exists()
    result = run(root, per_type=2, page_size=1)
    assert result['total'] == 8
    assert result['outbox'] == 12
    assert result['phases']['incremental']['updated'] == 4
    assert result['duplicateSourceIdentities'] == 0


def test_candidates_do_not_omit_original_match_or_review(etl_records, etl_database):
    policy = load_policy()
    rng = random.Random(203)
    base = etl_records[0]
    variants = [base.model_copy(update={'title_norm': ''.join(rng.choices('abcd甲乙丙丁 ', k=rng.randrange(1, 45))),
        'related_year': rng.choice([None, 2020, 2021, 2025]), 'doi_norm': rng.choice([None, '10.9999/a', '10.9999/b'])}) for _ in range(100)]
    variants += [base.model_copy(update={'title_norm': '', 'related_year': 1900}), base]
    variants += [base.model_copy(update={'title_norm': '截然不同', 'related_year': 1900, 'doi_norm': None, 'patent_no': 'CN12345A'}),
                 base.model_copy(update={'title_norm': 'another', 'related_year': 2026, 'doi_norm': '10.9999/a', 'patent_no': 'CN12345A'})]
    for left in variants:
        for right in variants:
            if compare(left, right, policy).action != 'new':
                assert possible(left, right, policy)
    with etl_database.transaction() as db:
        candidates = Candidates(db)
        for index, variant in enumerate(variants):
            candidates.put(index, [variant])
        for left in variants:
            actual = {key for key, _ in candidates.find(left, policy)}
            expected = {key for key, right in enumerate(variants) if compare(left, right, policy).action != 'new'}
            assert expected <= actual


def test_manifest_conflict_formal_gate_old_versions_and_attribution(tmp_path):
    root = tmp_path/'synthetic-input'
    registry = prepare(root, 2, 1)
    with pytest.raises(ValueError, match='参数不同'):
        prepare(root, 3, 1)
    database = Database(root/'synthetic-facts.sqlite3')
    source = register(database, registry)['9101']
    raw = record('paper', 1)
    cleaned = clean_batch([raw], source, formal=False).records
    with pytest.raises(ValueError, match='正式'):
        Merger(database).apply(cleaned, Receipt(event_id='formal',task_id='formal',shard_id='one',trace_id='test'))
    changed_attr = clean_batch([{**raw, 'attribution': 'SYNTHETIC attribution changed'}], source, formal=False).records[0]
    assert content_fingerprint(cleaned[0], load_policy()) == content_fingerprint(changed_attr, load_policy())
    merger = Merger(database, formal=False)
    def receipt(n):
        return Receipt(event_id=f'test-{n}', task_id='test', shard_id=f'page-{n}', trace_id='test')
    result = merger.apply(cleaned, receipt(1))
    assert merger.apply([changed_attr], receipt(2)).unchanged == 1
    with database.transaction() as db:
        assert db.one('SELECT attribution FROM out_source_ref')['attribution'] == changed_attr.attribution
    second = clean_batch([record('paper', 1, 2)], source, formal=False).records
    assert merger.apply(second, receipt(3)).updated == 1
    with pytest.raises(Conflict, match='旧来源版本'):
        merger.apply(cleaned, receipt(4))
    with database.transaction() as db:
        assert db.one('SELECT version FROM out_output WHERE id=?', (result.output_ids[0],))['version'] == 2


def test_local_index_versions_survive_restart_and_reject_same_version_corruption(tmp_path):
    path = tmp_path/'synthetic-index.sqlite3'
    index = LocalIndex(path)
    old = Projection('101', 1, {'title': 'SYNTHETIC old'})
    latest = Projection('101', 2, {'title': 'SYNTHETIC latest'})
    index.write('asp_outputs_v1', old)
    index.write('asp_outputs_v1', latest)
    restarted = LocalIndex(path)
    restarted.write('asp_outputs_v1', old)
    restarted.verify('asp_outputs_v1', [latest])
    restarted.verify_count('asp_outputs_v1', 1)
    with pytest.raises(ValueError, match='同版本'):
        restarted.write('asp_outputs_v1', Projection('101', 2, {'title': 'corrupt'}))
    with pytest.raises(ValueError, match='物理索引'):
        restarted.write('asp_outputs', latest)
    with pytest.raises(RuntimeError, match='对账'):
        restarted.verify('asp_outputs_v1', [old])
    with pytest.raises(RuntimeError, match='计数'):
        restarted.verify_count('asp_outputs_v1', 2)
