"""C2-03 真实公开源正式链路：来源登记→robots 预检→分页游标采集→正式清洗归并→索引→报告。

默认配置中真实来源的 ``permission_status`` 保持 pending、``publish_real`` 保持 false，
必须由数据/合规责任人在完成许可与合规评审后显式修改并留痕；代码不会自动批准真实来源。
"""
import hashlib
import json
import random
import time
from pathlib import Path
from typing import Any, Callable

from bulk.real_report import (
    INCREMENTAL_PREFIX as REAL_INCREMENTAL_PREFIX,
    INCREMENTAL_TRACE as REAL_INCREMENTAL_TRACE,
    BASE_PREFIX as REAL_BASE_PREFIX,
    BASE_TRACE as REAL_BASE_TRACE,
    REFETCH_PREFIX as REAL_REFETCH_PREFIX,
    REFETCH_TRACE as REAL_REFETCH_TRACE,
    build_real_report,
)
from collector.models import State
from collector.scheduler.engine import Engine
from collector.scheduler.limiter import DomainLimiter, RateLimited
from collector.scheduler.worker import Worker
from collector.sources.cursor import CursorStore
from collector.sources.errors import FetchFailure
from collector.sources.openalex import HttpTransport, OpenAlexSource
from collector.sources.real import OpenAlexConfig, load_openalex_config
from collector.sources import Source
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

BASE_GENERATION = 0
INCREMENTAL_GENERATION = 1


def _seed_fields_real(database: Database, config: OpenAlexConfig,
                      timestamp: str = "2026-12-18 00:00:00") -> None:
    """写入真实领域词典；名称来自配置，缺失时使用明确标识的占位名称。"""
    with database.transaction() as db:
        for code in config.field_codes:
            existing = db.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                              (code, config.taxonomy_version))
            if existing is None:
                field_id = identifier("field", config.taxonomy_version, code)
                name = config.field_names.get(code, f"真实领域 {code}")
                db.execute("INSERT INTO sch_field (id,code,name,taxonomy_version) VALUES (?,?,?,?)",
                           (field_id, code, name, config.taxonomy_version))


def _phase_specs(config: OpenAlexConfig, phase: str) -> tuple[int, str, str, str | None, list[str]]:
    pages = [f"page-{index:04d}" for index in range(1, config.api.max_pages + 1)]
    if phase == "base":
        return BASE_GENERATION, REAL_BASE_PREFIX, REAL_BASE_TRACE, None, pages
    if phase == "incremental":
        increment_filter = f"{config.api.incremental_filter}:{config.incremental_since}"
        return INCREMENTAL_GENERATION, REAL_INCREMENTAL_PREFIX, REAL_INCREMENTAL_TRACE, increment_filter, pages
    if phase == "refetch":
        return BASE_GENERATION, REAL_REFETCH_PREFIX, REAL_REFETCH_TRACE, None, pages[:1]
    raise ValueError(phase)


def _acquire(limiter: DomainLimiter, domain: str, interval: float, concurrency: int,
             sleep: Callable[[float], None], max_attempts: int = 200000) -> str:
    for _ in range(max_attempts):
        try:
            return limiter.acquire(domain, interval, concurrency)
        except RateLimited as error:
            sleep(max(0.0, error.retry_after))
    raise RuntimeError("限速等待步数超限")


def _preflight_under_limiter(adapter: OpenAlexSource, config: OpenAlexConfig, limiter: DomainLimiter,
                             sleep: Callable[[float], None], jitter: Callable[[], float],
                             max_attempts: int = 4) -> dict[str, Any]:
    """在域名限速租约内执行 robots 预检；可重试错误退避重试，永久错误失败关闭。"""
    source_def = config.source
    interval = source_def.effective_interval()
    concurrency = source_def.rate_limit.concurrency if source_def.rate_limit else 1
    for attempt in range(max_attempts):
        token = _acquire(limiter, source_def.domain, interval, concurrency, sleep)
        try:
            info = adapter.preflight()
        except FetchFailure as error:
            limiter.release(token)
            if not error.retryable or attempt == max_attempts - 1:
                raise
            delay = min(300.0, 2.0 * (2 ** attempt) * (1.0 + jitter()))
            sleep(delay)
            continue
        limiter.release(token)
        info = dict(info)
        info["robots_preflight_passed"] = True
        info["attempts"] = attempt + 1
        return info
    raise FetchFailure("ROBOTS_PREFLIGHT_FAILED", retryable=False)


def _run_task(engine: Engine, worker: Worker, task_id: str,
              sleep: Callable[[float], None], max_steps: int = 200000) -> Any:
    """推进单个任务到终态；限速/退避等待通过注入的 sleep 推进。"""
    steps = 0
    while True:
        task = engine.get(task_id)
        if task.state in {State.SUCCESS, State.FAILED, State.STOPPED}:
            break
        wait = worker.step(task_id)
        if wait > 0:
            sleep(max(0.0, wait))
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


def _merge_task_real(database: Database, merger: Merger, task: Any, source_spec: SourceSpec,
                     snapshot_root: Path) -> dict[str, Any]:
    """读取真实快照→校验 synthetic=false→正式清洗→经唯一入口 merge 入库。"""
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
            if not path.exists() and (snapshot_root / path).exists():
                path = snapshot_root / path
        payload = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(payload, dict) or payload.get("synthetic") is not False:
            raise ValueError(f"真实来源快照必须显式标记 synthetic=false {path}")
        records = payload.get("records")
        if not isinstance(records, list):
            raise ValueError(f"真实来源快照 records 非法 {path}")
        for record in records:
            if not isinstance(record, dict) or record.get("synthetic") is not False:
                raise ValueError(f"真实来源快照记录必须显式标记 synthetic=false {path}")
        cleaned = clean_batch(records, source_spec, formal=True)
        result = merger.apply(cleaned.records, _snapshot_receipt(task, shard))
        summary["shards"] += 1
        summary["input"] += len(records)
        summary["created"] += result.created
        summary["updated"] += result.updated
        summary["unchanged"] += result.unchanged
        summary["governance"] += result.governance
        summary["notices"] += result.notices
        summary["replayed"] += int(result.replayed)
        summary["skipped"] += cleaned.skipped
        summary["warning_count"] += cleaned.warning_count
    return summary


def _initial_cursors(task: Any) -> dict[str, str | None]:
    """从已完成分片检查点恢复下一待执行分片的游标，支持进程中断后续采。"""
    shards = sorted(task.shards, key=lambda item: item.seq)
    cursors: dict[str, str | None] = {}
    for index in range(1, len(shards)):
        previous, current = shards[index - 1], shards[index]
        if previous.status != "SUCCESS" or current.status == "SUCCESS" or not previous.checkpoint:
            continue
        try:
            state = json.loads(previous.checkpoint)
        except ValueError as error:
            raise RuntimeError(f"分片检查点不是合法 JSON {task.task_id}/{previous.shard_id}") from error
        if not isinstance(state, dict) or "next_cursor" not in state:
            raise RuntimeError(f"分片检查点缺少 next_cursor {task.task_id}/{previous.shard_id}")
        next_cursor = state.get("next_cursor")
        if next_cursor is not None and not isinstance(next_cursor, str):
            raise RuntimeError(f"分片检查点 next_cursor 非法 {task.task_id}/{previous.shard_id}")
        cursors[current.shard_id] = next_cursor
    return cursors


def _checkpoint_last_external(checkpoint: str | None) -> str | None:
    if not checkpoint:
        return None
    try:
        state = json.loads(checkpoint)
    except ValueError:
        return None
    if isinstance(state, dict):
        value = state.get("last_external_id")
        return value if isinstance(value, str) else None
    return None


def _preflight_path(work_dir: Path, phase: str) -> Path:
    return work_dir / "collector" / f"robots-preflight-{phase}.json"


def _run_phase(engine: Engine, database: Database, merger: Merger, cursor: CursorStore,
               config: OpenAlexConfig, source: Source, source_spec: SourceSpec,
               limiter: DomainLimiter, clock: Callable[[], float], sleep: Callable[[float], None],
               jitter: Callable[[], float], transport: HttpTransport | None,
               work_dir: Path, phase: str) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    generation, prefix, trace_id, phase_filter, shard_ids = _phase_specs(config, phase)
    task_id = f"{prefix}-{config.source.source_code}"
    engine.create(task_id, source, shard_ids, trace_id, source.config_version)
    task = engine.get(task_id)
    adapter = OpenAlexSource(config, transport=transport, clock=clock, phase_filter=phase_filter,
                             initial_cursors=_initial_cursors(task))
    worker = Worker(engine, source, adapter)
    preflight_file = _preflight_path(work_dir, phase)
    if task.state != State.SUCCESS:
        preflight = _preflight_under_limiter(adapter, config, limiter, sleep, jitter)
        preflight_file.write_text(json.dumps(preflight, ensure_ascii=False, indent=2) + "\n",
                                  encoding="utf-8")
        task = _run_task(engine, worker, task_id, sleep)
    elif preflight_file.exists():
        preflight = json.loads(preflight_file.read_text(encoding="utf-8"))
        preflight["source"] = "cached_previous_run"
    else:
        preflight = {"robots_preflight_passed": False, "source": "task_already_success_without_artifact"}
    summary = _merge_task_real(database, merger, task, source_spec, work_dir / "collector" / "snapshots")
    summary.update(phase=phase, source_code=config.source.source_code, generation=generation)
    for index, shard in enumerate(task.shards):
        if shard.status != "SUCCESS":
            continue
        checkpoint = shard.checkpoint or ""
        cursor.advance(config.source.source_code, generation, shard.shard_id, index + 1,
                       checkpoint, _checkpoint_last_external(checkpoint))
    return [summary], preflight


def _state_digest(database: Database) -> str:
    with database.transaction() as db:
        rows = db.all("SELECT id,version,content_hash,is_public,is_simulated FROM out_output ORDER BY id")
    material = json.dumps(rows, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(material).hexdigest()


def _state_counts(database: Database) -> tuple[int, int]:
    with database.transaction() as db:
        outputs = int(db.one("SELECT COUNT(*) AS n FROM out_output")["n"])
        events = int(db.one("SELECT COUNT(*) AS n FROM evt_outbox")["n"])
    return outputs, events


def _consume_incremental_events(database: Database, index: OutputIndex) -> dict[str, Any]:
    with database.transaction() as db:
        rows = db.all("SELECT event_id,payload FROM evt_outbox WHERE payload LIKE ? ORDER BY created_at",
                      (f'%"traceId":"{REAL_INCREMENTAL_TRACE}"%',))
    consumed, errors = 0, []
    for row in rows:
        event = OutputEvent.model_validate_json(row["payload"])
        try:
            index.consume(event)
            consumed += 1
        except Exception as error:
            errors.append({"event_id": row["event_id"], "error": str(error)})
            raise
    return {"events": len(rows), "consumed": consumed, "errors": errors}


def _verify_or_sync_index(database: Database, local_es: LocalElasticsearch, active: str,
                          batch_size: int = 200) -> dict[str, Any]:
    """逐批对账当前物理索引与事实；不一致时按事实重建投影并再次对账。"""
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


def run_real_pipeline(
    work_dir: Path = Path("build/c2-03-real"),
    config_path: Path = Path("data-plane/config/c2-03-openalex.json"),
    template_path: Path = Path("docs/05-构件设计/database/es/mappings/asp_outputs.template.json"),
    *,
    transport: HttpTransport | None = None,
    clock: Callable[[], float] | None = None,
    sleep: Callable[[float], None] | None = None,
    jitter: Callable[[], float] | None = None,
    clock_mode: str | None = None,
    transport_mode: str | None = None,
) -> dict[str, Any]:
    """执行真实公开源正式链路；默认配置未获人工批准时在登记阶段失败关闭。"""
    work_dir = Path(work_dir)
    work_dir.mkdir(parents=True, exist_ok=True)
    (work_dir / "collector").mkdir(parents=True, exist_ok=True)
    (work_dir / "index").mkdir(parents=True, exist_ok=True)
    config = load_openalex_config(Path(config_path))
    config_path = Path(config_path)
    clock_callable = clock or time.time
    sleep_callable = sleep or time.sleep
    jitter_callable = jitter or random.random
    effective_clock_mode = clock_mode or ("virtual" if clock is not None else "system")
    effective_transport_mode = transport_mode or ("mock" if transport is not None else "http")

    database = Database(work_dir / "facts.sqlite3")
    database.initialize_fixture()
    registrations = register_sources(database, [config.source.to_registration()])
    (work_dir / "source-registration.json").write_text(
        json.dumps({"synthetic": False, "sources": registrations}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8")
    _seed_fields_real(database, config)

    source = config.source.to_source()
    source_spec = SourceSpec.model_validate(config.source.to_etl_source(
        config.taxonomy_version, config.field_mapping, config.field_keywords))
    settings = Settings(
        db_path=work_dir / "collector" / "execution.sqlite3",
        snapshot_dir=work_dir / "collector" / "snapshots",
        max_retries=3, timeout_seconds=3600,
    )
    engine = Engine(settings, clock=clock_callable, jitter=jitter_callable)
    limiter = DomainLimiter(engine.database, clock_callable)
    cursor = CursorStore(work_dir / "collector" / "cursors.sqlite3")
    merger = Merger(database, formal=True, publish_real=config.publish_real)
    local_es = LocalElasticsearch(work_dir / "index" / "local-index.sqlite3")
    index = OutputIndex(database, local_es)

    phases: dict[str, list[dict[str, Any]]] = {}
    preflights: dict[str, dict[str, Any]] = {}
    phases["base"], preflights["base"] = _run_phase(
        engine, database, merger, cursor, config, source, source_spec, limiter, clock_callable,
        sleep_callable, jitter_callable, transport, work_dir, "base")

    had_active = local_es.active() is not None
    base_index_rebuilt = False
    if not had_active:
        index.rebuild("asp_outputs_v1", Path(template_path), batch_size=200)
        base_index_rebuilt = True

    phases["incremental"], preflights["incremental"] = _run_phase(
        engine, database, merger, cursor, config, source, source_spec, limiter, clock_callable,
        sleep_callable, jitter_callable, transport, work_dir, "incremental")
    consumed = _consume_incremental_events(database, index)

    before_digest, before_outputs, before_events = _state_digest(database), *_state_counts(database)
    phases["refetch"], preflights["refetch"] = _run_phase(
        engine, database, merger, cursor, config, source, source_spec, limiter, clock_callable,
        sleep_callable, jitter_callable, transport, work_dir, "refetch")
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
        "config": config, "config_path": config_path, "template_path": Path(template_path),
        "phases": phases, "preflights": preflights, "base_index_rebuilt": base_index_rebuilt,
        "active_index": active, "index_check": index_check, "incremental_events": consumed,
        "refetch": refetch_summary, "registrations": registrations,
        "clock_mode": effective_clock_mode, "transport_mode": effective_transport_mode,
    }
    return build_real_report(work_dir, database, engine, local_es, cursor, context)
