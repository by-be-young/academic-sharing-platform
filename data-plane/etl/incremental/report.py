"""从持久事实和采集回执复算来源、许可、重复率与 SRC-COMP-1 完整率。"""
import json
from collections import Counter
from pathlib import Path

from collector.models import Execution
from etl.index.facts import batches
from etl.incremental.local_index import LocalIndex
from etl.merge.database import Database
from commons.storage import Database as CollectorDatabase


def report(root: Path) -> dict:
    database = Database(root/'synthetic-facts.sqlite3')
    missing = Counter({field: 0 for field in ('summary.title', 'summary.relatedDate', 'authorships', 'institutions', 'fields', 'abstract', 'sources')})
    index = LocalIndex(root/'synthetic-index.sqlite3')
    with database.transaction() as db:
        types = {r['output_type']: r['n'] for r in db.all('SELECT output_type,COUNT(*) n FROM out_output GROUP BY output_type ORDER BY output_type')}
        total = sum(types.values())
        fully_complete = 0
        for items in batches(db, 1000):
            index.verify(index.active(), items)
            for item in items:
                doc = item.document
                absent = {'summary.title': not doc.get('title'), 'summary.relatedDate': doc.get('date_precision') == 'unknown',
                    'authorships': not doc.get('authors'), 'institutions': not doc.get('institution_ids'),
                    'fields': not any(code != 'UNCLASSIFIED' for code in doc.get('field_codes', [])),
                    'abstract': not doc.get('abstract'), 'sources': not doc.get('source_urls')}
                missing.update(key for key, value in absent.items() if value)
                fully_complete += int(not any(absent.values()))
        index.verify_count(index.active(), total)
        sources = db.all('SELECT c.id,c.name,c.license,c.attribution,COUNT(*) n FROM col_source c JOIN out_source_ref r ON r.source_id=c.id GROUP BY c.id,c.name,c.license,c.attribution ORDER BY c.id')
        outbox = db.one('SELECT COUNT(*) n FROM evt_outbox')['n']
        pending = db.one('SELECT COUNT(*) n FROM evt_outbox WHERE published_at IS NULL')['n']
        provenance_missing = db.one("SELECT COUNT(*) n FROM out_source_ref WHERE attribution IS NULL OR attribution='' OR source_url IS NULL OR snapshot_key IS NULL")['n']
        versions = {str(r['version']): r['n'] for r in db.all('SELECT version,COUNT(*) n FROM out_output GROUP BY version ORDER BY version')}
        governance = db.one('SELECT COUNT(*) n FROM gov_governance_item')['n']
        simulated = db.one('SELECT COUNT(*) n FROM out_output WHERE is_simulated=1')['n']
        duplicate_identities = db.one('SELECT COUNT(*) n FROM (SELECT source_id,external_id FROM out_source_ref GROUP BY source_id,external_id HAVING COUNT(*)>1) d')['n']
    with CollectorDatabase(root/'collector.sqlite3').transaction() as db:
        tasks = [Execution.model_validate_json(row[0]) for row in db.execute('SELECT body FROM executions ORDER BY task_id').fetchall()]
    phases = {}
    checkpoints = json.loads((root/'etl-checkpoints.json').read_text(encoding='utf-8'))
    for phase in ('full', 'repeat', 'incremental'):
        entries = [value for value in checkpoints.values() if value['phase'] == phase]
        phases[phase] = {key: sum(value[key] for value in entries) for key in ('input', 'created', 'updated', 'unchanged', 'governance')}
        phases[phase]['acknowledgedPages'] = len(entries)
    full, repeat = phases['full'], phases['repeat']
    licenses = Counter()
    for source in sources:
        licenses[source['license']] += source['n']
    return dict(dataset='synthetic-c2-03-v1', synthetic=True, storage='isolated SQLite', indexBackend='durable offline OutputIndex adapter',
        total=total, byType=types, versions=versions, simulated=simulated, sources=sources, licenses=dict(licenses),
        phases=phases, duplicateSourceIdentities=duplicate_identities,
        initialDuplicateRate=(full['input']-full['created'])/full['input'] if full['input'] else None,
        repeatedCaptureDuplicateRate=repeat['unchanged']/repeat['input'] if repeat['input'] else None,
        completeness=dict(ruleVersion='SRC-COMP-1', applicableFields=7, totalSlots=7*total, missingByField=dict(missing),
            presentSlots=7*total-sum(missing.values()), fieldRate=(7*total-sum(missing.values()))/(7*total) if total else None,
            completeRecords=fully_complete, completeRecordRate=fully_complete/total if total else None),
        provenanceMissing=provenance_missing, governance=governance, outbox=outbox, pendingOutbox=pending,
        tasks=[dict(taskId=t.task_id, state=t.state, fetched=t.fetched, retries=sum(s.failures for s in t.shards),
                    cursors=[s.checkpoint for s in t.shards]) for t in tasks],
        downstreamAvailable=pending == 0 and bool(total))
