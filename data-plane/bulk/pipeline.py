"""C2-03 全链路编排：登记→采集分页/游标/重试→清洗去重归并→本地索引投影→报告。"""
import hashlib
import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from bulk.report import build_report
from collector.models import State
from collector.scheduler.engine import Engine
from collector.scheduler.worker import Worker
from collector.sources.catalog import CatalogConfig, CatalogSource, load_catalog_config
from collector.sources.cursor import CursorStore
from commons.config import Settings
from etl.clean import clean_batch
from etl.events import OutputEvent
from etl.index.facts import batches
from etl.index.local import LocalElasticsearch
from etl.index.operations import OutputIndex
from etl.merge import Merger, identifier
from etl.merge.database import Database
from etl.merge.registration import register_sources
from etl.models import Receipt, SourceSpec

BASE_TRACE = "c203-g0-trace"
INCREMENTAL_TRACE = "c203-g1-trace"
REFETCH_TRACE = "c203-rf-trace"
BASE_PREFIX = "c203-g0"
INCREMENTAL_PREFIX = "c203-g1"
REFETCH_PREFIX = "c203-rf"
VIRTUAL_EPOCH = 1797465600.0


@dataclass
class Clock:
    """虚拟时钟：冻结真实等待，使万级限速/退避流程可重复且快速执行。"""

    value: float = VIRTUAL_EPOCH

    def __call__(self) -> float:
        return self.value

    def advance(self, seconds: float) -> None:
        self.value += max(0.0, float(seconds))


def _seed_fields(database: Database, config: CatalogConfig, timestamp: str = "2026-12-17 00:00:00") -> None:
    with database.transaction() as db:
        for index, code in enumerate(config.field_codes, start=1):
            existing = db.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                              (code, config.taxonomy_version))
            if existing is None:
                field_id = identifier("field", config.taxonomy_version, code)
                db.execute("INSERT INTO sch_field (id,code,name,taxonomy_version) VALUES (?,?,?,?)",
                           (field_id, code, f"合成领域 {code}", config.taxonomy_version))


def _run_task(engine: Engine, worker: Worker, task_id: str, clock: Clock, max_steps: int = 200000) -> Any:
    """推进单个任务直到终态；限速/退避等待通过虚拟时钟跳过。"""
    steps = 0
    while True:
        task = engine.get(task_id)
        if task.state in {State.SUCCESS, State.FAILED, State.STOPPED}:
            break
        wait = worker.step(task_id)
        if wait > 0:
            clock.advance(wait)
        steps += 1
        if steps > max_steps:
            raise RuntimeError(f"任务推进步数超限 {task_id}")
    task = engine.get(task_id)
    if task.state != State.SUCCESS:
        raise RuntimeError(f"任务未成功 {task_id}: {task.state.value}")
    return task


def _snapshot_receipt(task: Any, shard: Any) -> Receipt:
    return Receipt(event_id=f"evt-{task.task_id}-{shard.shard_id}", task_id=task.task_id,
                   shard_id=shard.shard_id, trace_id=task.trace_id)


def _merge_task(database: Database, merger: Merger, task: Any, source_spec: SourceSpec,
                snapshot_root: Path) -> dict[str, Any]:
    """读取成功分片快照→清洗→经唯一入口 merge 入库。"""
    summary: dict[str, Any] = {
        "task_id": task.task_id, "input": 0, "created": 0, "updated": 0, "unchanged": 0,
        "governance": 0, "notices": 0, "replayed": 0, "skipped": 0, "warning_count": 0,
        "shards": 0,
    }
    for shard in task.shards:
        if shard.status != "SUCCESS" or not shard.snapshot_path:
            raise RuntimeError(f"分片缺少成功快照 {task.task_id}/{shard.shard_id}")
        path = Path(shard.snapshot_path)
        if not path.is_absolute():
            # 快照路径由 worker 以相对 work_dir 的形式登记；兼容相对 cwd 直接读取。
            if not path.exists() and (snapshot_root / path).exists():
                path = snapshot_root / path
        payload = json.loads(path.read_text(encoding="utf-8"))
        if payload.get("synthetic") is not True:
            raise ValueError(f"快照缺少合成标记 {path}")
        cleaned = clean_batch(payload.get("records") or [], source_spec, formal=False)
        result = merger.apply(cleaned.records, _snapshot_receipt(task, shard))
        summary["shards"] += 1
        summary["input"] += len(payload.get("records") or [])
        summary["created"] += result.created
        summary["updated"] += result.updated
        summary["unchanged"] += result.unchanged
        summary["governance"] += result.governance
        summary["notices"] += result.notices
        summary["replayed"] += int(result.replayed)
        summary["skipped"] += cleaned.skipped
        summary["warning_count"] += cleaned.warning_count
    return summary


def _task_specs(config: CatalogConfig, catalog: CatalogSource, phase: str) -> tuple[int, list[str], str]:
    if phase == "base":
        return config.base_generation, catalog.page_ids(config.base_generation), BASE_TRACE
    if phase == "incremental":
        return config.incremental_generation, catalog.page_ids(config.incremental_generation), INCREMENTAL_TRACE
    if phase == "refetch":
        page_ids = catalog.page_ids(config.base_generation)
        if not page_ids:
            raise ValueError("无可重复抓取分页")
        return config.base_generation, page_ids[:1], REFETCH_TRACE
    raise ValueError(phase)


def _state_digest(database: Database) -> str:
    with database.transaction() as db:
        rows = db.all("SELECT id,version,content_hash FROM out_output ORDER BY id")
    material = json.dumps(rows, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(material).hexdigest()


def _state_counts(database: Database) -> tuple[int, int]:
    with database.transaction() as db:
        outputs = int(db.one("SELECT COUNT(*) AS n FROM out_output")["n"])
        events = int(db.one("SELECT COUNT(*) AS n FROM evt_outbox")["n"])
    return outputs, events


def _run_phase(engine: Engine, workers: dict[str, Worker], merger: Merger, cursor: CursorStore,
               config: CatalogConfig, catalogs: dict[str, CatalogSource], database: Database,
               clock: Clock, phase: str, work_dir: Path) -> list[dict[str, Any]]:
    summaries: list[dict[str, Any]] = []
    generation, _, trace_id = _task_specs(config, next(iter(catalogs.values())), phase)
    prefix = {"base": BASE_PREFIX, "incremental": INCREMENTAL_PREFIX, "refetch": REFETCH_PREFIX}[phase]
    for source_def in config.sources:
        catalog = catalogs[source_def.source_code]
        _, shard_ids, trace_id = _task_specs(config, catalog, phase)
        task_id = f"{prefix}-{source_def.source_code}"
        source = source_def.to_source()
        engine.create(task_id, source, shard_ids, trace_id, source.config_version)
        task = _run_task(engine, workers[source_def.source_code], task_id, clock)
        source_spec = SourceSpec.model_validate(source_def.to_etl_source(config.taxonomy_version, config.field_codes))
        summary = _merge_task(database, merger, task, source_spec, work_dir / "collector" / "snapshots")
        summary.update(phase=phase, source_code=source_def.source_code, generation=generation)
        summaries.append(summary)
        for index, shard in enumerate(task.shards):
            last_external = shard.checkpoint.rsplit(":", 1)[-1] if shard.checkpoint else None
            cursor.advance(source_def.source_code, generation, shard.shard_id, index + 1,
                           shard.checkpoint or "", last_external)
    return summaries


def _consume_incremental_events(database: Database, index: OutputIndex) -> dict[str, Any]:
    with database.transaction() as db:
        rows = db.all("SELECT event_id,payload FROM evt_outbox WHERE payload LIKE ? ORDER BY created_at",
                      (f'%"traceId":"{INCREMENTAL_TRACE}"%',))
    consumed, errors = 0, []
    for row in rows:
        event = OutputEvent.model_validate_json(row["payload"])
        try:
            index.consume(event)
            consumed += 1
        except Exception as error:  # 报告保留失败事件，便于定位而不掩盖异常。
            errors.append({"event_id": row["event_id"], "error": str(error)})
            raise
    return {"events": len(rows), "consumed": consumed, "errors": errors}


def _verify_or_sync_index(database: Database, local_es: LocalElasticsearch, active: str,
                          batch_size: int = 200) -> dict[str, Any]:
    """先逐批对账当前物理索引与事实；不一致时按事实重建到同一版本化索引并再次对账。"""
    synced = False
    try:
        expected_total = 0
        with database.transaction() as db:
            for items in batches(db, batch_size):
                local_es.verify(active, items)
                expected_total += len(items)
        local_es.verify_count(active, expected_total)
        return {"verified": True, "synced_from_facts": False, "documents": expected_total}
    except RuntimeError:
        synced = True
        expected_total = 0
        with database.transaction() as db:
            for items in batches(db, batch_size):
                for item in items:
                    local_es.write(active, item)
                local_es.verify(active, items)
                expected_total += len(items)
        local_es.verify_count(active, expected_total)
        return {"verified": True, "synced_from_facts": synced, "documents": expected_total}


def run_pipeline(work_dir: Path = Path("build/c2-03"),
                 manifest_path: Path = Path("data-plane/config/c2-03-synthetic-catalog.json"),
                 template_path: Path = Path("docs/05-构件设计/database/es/mappings/asp_outputs.template.json")) -> dict[str, Any]:
    """执行完整 C2-03 链路；重复执行复用执行库/事实库/索引并保持幂等。"""
    work_dir = Path(work_dir)
    work_dir.mkdir(parents=True, exist_ok=True)
    (work_dir / "collector").mkdir(parents=True, exist_ok=True)
    (work_dir / "index").mkdir(parents=True, exist_ok=True)
    config = load_catalog_config(Path(manifest_path))
    config_path = Path(manifest_path)
    catalogs = {source.source_code: CatalogSource(config, source) for source in config.sources}

    database = Database(work_dir / "facts.sqlite3")
    database.initialize_fixture()
    registrations = register_sources(database, [source.to_registration() for source in config.sources])
    (work_dir / "source-registration.json").write_text(
        json.dumps({"synthetic": True, "sources": registrations}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")
    _seed_fields(database, config)

    clock = Clock()
    settings = Settings(
        db_path=work_dir / "collector" / "execution.sqlite3",
        snapshot_dir=work_dir / "collector" / "snapshots",
        max_retries=3, timeout_seconds=1800,
    )
    engine = Engine(settings, clock=clock, jitter=lambda: 0.5)
    workers = {
        source.source_code: Worker(engine, source.to_source(), catalogs[source.source_code])
        for source in config.sources
    }
    cursor = CursorStore(work_dir / "collector" / "cursors.sqlite3")
    merger = Merger(database, formal=False, publish_synthetic=True)
    local_es = LocalElasticsearch(work_dir / "index" / "local-index.sqlite3")
    index = OutputIndex(database, local_es)

    phases: dict[str, list[dict[str, Any]]] = {}
    phases["base"] = _run_phase(engine, workers, merger, cursor, config, catalogs, database, clock, "base", work_dir)

    had_active = local_es.active() is not None
    base_index_rebuilt = False
    if not had_active:
        index.rebuild("asp_outputs_v1", Path(template_path), batch_size=200)
        base_index_rebuilt = True

    phases["incremental"] = _run_phase(engine, workers, merger, cursor, config, catalogs, database,
                                       clock, "incremental", work_dir)
    consumed = _consume_incremental_events(database, index)

    before_digest, before_outputs, before_events = _state_digest(database), *_state_counts(database)
    for catalog in catalogs.values():
        catalog.prepare_refetch()
    phases["refetch"] = _run_phase(engine, workers, merger, cursor, config, catalogs, database,
                                   clock, "refetch", work_dir)
    after_digest, after_outputs, after_events = _state_digest(database), *_state_counts(database)
    refetch_summaries = phases["refetch"]
    refetch_summary = {
        "records_processed": sum(item["input"] for item in refetch_summaries),
        "merge_input": sum(item["input"] for item in refetch_summaries),
        "merge_created": sum(item["created"] for item in refetch_summaries),
        "merge_updated": sum(item["updated"] for item in refetch_summaries),
        "merge_unchanged": sum(item["unchanged"] for item in refetch_summaries),
        "merge_replayed_receipts": sum(item["replayed"] for item in refetch_summaries),
        "outputs_before": before_outputs,
        "outputs_after": after_outputs,
        "outbox_events_before": before_events,
        "outbox_events_after": after_events,
        "new_outbox_events": after_events - before_events,
        "facts_digest_before": before_digest,
        "facts_digest_after": after_digest,
        "idempotent": (before_outputs == after_outputs and before_events == after_events
                       and before_digest == after_digest
                       and sum(item["created"] for item in refetch_summaries) == 0
                       and sum(item["updated"] for item in refetch_summaries) == 0),
    }

    active = local_es.active()
    if active is None:
        raise RuntimeError("成果索引别名未发布")
    index_check = _verify_or_sync_index(database, local_es, active)

    engine.export(work_dir / "collector-events.jsonl")
    context: dict[str, Any] = {
        "config": config, "manifest_path": config_path, "template_path": Path(template_path),
        "phases": phases, "base_index_rebuilt": base_index_rebuilt,
        "active_index": active, "index_check": index_check, "incremental_events": consumed,
        "refetch": refetch_summary, "registrations": registrations,
    }
    report = build_report(work_dir, database, engine, local_es, cursor, context)
    return report
