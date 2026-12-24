"""把同一隔离合成事实/Outbox 投影到独立 ES；不触达已有共享索引。"""
import json
from pathlib import Path
from urllib.parse import urlsplit

from collector.bulk import write_json
from etl.events import OutputEvent
from etl.index.__main__ import TEMPLATE
from etl.index.elasticsearch import Elasticsearch, require_index
from etl.index.facts import batches
from etl.index.operations import OutputIndex
from etl.merge.database import Database


def project(root: Path, endpoint: str, version: int) -> dict:
    """首跑需全新独立 ES，后续只允许相同集群/物理索引的事件重放。"""
    if urlsplit(endpoint).hostname not in {'127.0.0.1', 'localhost', '::1'}:
        raise ValueError('合成数据只允许独立的本机测试 ES')
    target = f'asp_outputs_v{version}'
    require_index(target)
    es = Elasticsearch(endpoint)
    info = es.request('GET', '/')
    marker = root/'real-es-binding.json'
    binding = dict(clusterUuid=info['cluster_uuid'], index=target)
    database = Database(root/'synthetic-facts.sqlite3')
    consumer = OutputIndex(database, es)
    if marker.exists():
        if json.loads(marker.read_text(encoding='utf-8')) != binding or es.active() != target:
            raise ValueError('ES 集群或索引绑定变化，使用新隔离实例和工作目录')
    else:
        if es.active() is not None or es.request('GET', '/_resolve/index/asp_outputs_v*')['indices']:
            raise ValueError('首跑必须使用全新独立 ES，不覆盖现有索引')
        consumer.rebuild(target, TEMPLATE, 1000)
        write_json(marker, binding)
    with database.transaction() as db:
        events = db.all('SELECT payload FROM evt_outbox ORDER BY created_at,event_id')
    for row in events:
        consumer.consume(OutputEvent.model_validate_json(row['payload']))
    with database.transaction() as db:
        count = db.one('SELECT COUNT(*) n FROM out_output')['n']
        for items in batches(db, 1000):
            es.verify(target, items)
        es.verify_count(target, count)
    result = dict(backend='Elasticsearch', version=info['version']['number'], total=count,
                  eventsReplayed=len(events), physicalIndex=target, readAlias='asp_outputs', verified=True)
    write_json(root/'real-es.json', result)
    return result
