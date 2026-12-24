"""串联现有 Worker、清洗、Merger、Outbox 和版本化索引消费者。"""
import json
from pathlib import Path
from typing import Callable

from collector.bulk import prepare, write_json
from collector.models import State
from collector.scheduler.engine import Engine
from collector.scheduler.worker import Worker
from collector.sources.synthetic import SyntheticSource
from commons.config import Settings
from etl.clean import clean_batch
from etl.events import OutputEvent
from etl.index.facts import batches
from etl.index.operations import OutputIndex
from etl.incremental.local_index import LocalIndex
from etl.merge import Merger
from etl.merge.database import Database
from etl.merge.outbox import Publisher
from etl.merge.synthetic import publish_simulated, register
from etl.models import Receipt


class IndexTransport:
    """本地确认适配器：消费成功后确认 Outbox，失败则原 eventId 保留重投。"""
    def __init__(self, consumer: OutputIndex):
        self.consumer = consumer

    def publish(self, event: OutputEvent) -> bool:
        self.consumer.consume(event)
        return True


def run(root: Path, *, per_type: int = 2500, page_size: int = 1000,
        phases: tuple[str, ...] = ('full', 'repeat', 'incremental'),
        checkpoint: Callable[[str], None] = lambda stage: None) -> dict:
    """稳定任务键支持进程重启；ETL/索引失败不推进消费游标。"""
    registry = prepare(root, per_type, page_size)
    database = Database(root / 'synthetic-facts.sqlite3')
    specs = register(database, registry)
    clock = [1797465600.0]
    engine = Engine(Settings(db_path=root/'collector.sqlite3', snapshot_dir=root/'synthetic-snapshots'),
                    clock=lambda: clock[0], jitter=lambda: 0.5)
    index = LocalIndex(root/'synthetic-index.sqlite3')
    consumer = OutputIndex(database, index)
    publisher = Publisher(database, IndexTransport(consumer))
    merger = Merger(database, formal=False)
    status_path = root / 'etl-checkpoints.json'
    status = json.loads(status_path.read_text(encoding='utf-8')) if status_path.exists() else {}
    for phase in phases:
        if phase not in {'full', 'repeat', 'incremental'}:
            raise ValueError('未知采集阶段')
        for source in registry.sources:
            path = (root/'input'/f'synthetic-{source.source_type}-incremental.json'
                    if phase == 'incremental' else Path(source.mock_data_ref))
            synthetic = SyntheticSource(path)
            task_id = f'c203-{phase}-{source.source_type}'
            trace = task_id
            task = engine.create(task_id, source, list(synthetic.pages), trace, source.config_version)
            # 虚拟时钟只推进本地合成等待，不发网络请求；从日志时间恢复单调时点。
            if task.started_at:
                clock[0] = max(clock[0], task.started_at.timestamp(), task.retry_at)
            worker = Worker(engine, source, synthetic)
            while engine.get(task_id).state not in {State.SUCCESS, State.FAILED, State.STOPPED}:
                delay = worker.step(task_id)
                clock[0] += max(delay, 0.01)
            task = engine.get(task_id)
            if task.state != State.SUCCESS:
                raise RuntimeError(f'采集未完成：{task_id} {task.state}')
            for shard in task.shards:
                snapshot = root/'synthetic-snapshots'/task_id/f'synthetic-{shard.shard_id}.json'
                raw = json.loads(snapshot.read_text(encoding='utf-8'))['records']
                for item in raw:
                    item['snapshot_key'] = snapshot.as_posix()
                cleaned = clean_batch(raw, specs[source.source_id], formal=False)
                if cleaned.skipped:
                    # 拒绝页保留独立诊断，不能推进成功游标或混入已确认统计。
                    write_json(root/'rejections'/task_id/f'{shard.shard_id}.json', {
                        'input': len(raw), 'rejected': cleaned.skipped, 'committed': False,
                        'rejections': [r.model_dump() for r in cleaned.rejections]})
                    raise ValueError('生成的合成页面含不可清洗记录，停止前移游标')
                result = merger.apply(cleaned.records, Receipt(event_id=f'{task_id}-{shard.shard_id}',
                    task_id=task_id, shard_id=shard.shard_id, trace_id=trace))
                checkpoint('after_merge')
                publish_simulated(database)
                while publisher.run_once():
                    pass
                checkpoint('after_index')
                # 先逐条对账，再提交 ETL 游标；采集成功与下游可用分列。
                with database.transaction() as db:
                    from etl.index.facts import load
                    projections = [load(db, oid) for oid in result.output_ids]
                    index.verify(index.active(), projections)
                checkpoint('before_checkpoint')
                key = f'{task_id}/{shard.shard_id}'
                status[key] = dict(phase=phase, sourceId=source.source_id, cursor=shard.checkpoint,
                    snapshot=snapshot.as_posix(), input=result.input, created=result.created, updated=result.updated,
                    unchanged=result.unchanged, governance=result.governance, notices=result.notices,
                    rejected=cleaned.skipped, downstreamAvailable=True)
                write_json(status_path, status)
                print(f'{key}: created={result.created}, updated={result.updated}, unchanged={result.unchanged}, replayed={result.replayed}', flush=True)
            print(f'{task_id}: {task.fetched} records, {sum(s.failures for s in task.shards)} retries', flush=True)
    with database.transaction() as db:
        count = db.one('SELECT COUNT(*) n FROM out_output')['n']
        for items in batches(db, 1000):
            index.verify(index.active(), items)
        index.verify_count(index.active(), count)
    engine.export(root/'synthetic-receipts.jsonl')
    from etl.incremental.report import report
    result = report(root)
    write_json(root/'quality.json', result)
    return result
