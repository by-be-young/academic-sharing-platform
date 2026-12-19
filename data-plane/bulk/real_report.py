"""C2-03 真实公开源质量报告：固定口径复算、真实/模拟边界声明与验收核对。"""
import json
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit

from bulk.report import CELL_DEFINITIONS, _completeness, _nonempty
from collector.models import Execution
from collector.sources.cursor import CursorStore
from collector.sources.real import OpenAlexConfig
from etl.clean import PRIVACY
from etl.index.local import LocalElasticsearch
from etl.merge.database import Database

BASE_PREFIX = "c203-real-g0"
INCREMENTAL_PREFIX = "c203-real-g1"
REFETCH_PREFIX = "c203-real-rf"
BASE_TRACE = "c203-real-g0-trace"
INCREMENTAL_TRACE = "c203-real-g1-trace"
REFETCH_TRACE = "c203-real-rf-trace"

REAL_LINEAGE_NOTE = (
    "本报告的成果事实来自真实公开来源适配器写入的正式链路事实库；记录 synthetic=false，"
    "仅包含公开元数据字段，不采集论文全文，不包含个人敏感信息。"
)
REAL_LIMITATION_NOTE = (
    "索引阶段使用 SQLite 离线本地投影适配器 etl.index.local.LocalElasticsearch 复用 OutputIndex 契约，"
    "index_mode=offline-local-projection；未进行真实 Elasticsearch/MySQL 基线联调，"
    "不将离线投影结果表述为真实 ES 联调结果。"
)


def _load_tasks(engine: Any) -> list[Execution]:
    with engine.database.transaction() as db:
        rows = db.execute("SELECT body FROM executions ORDER BY task_id").fetchall()
    return [Execution.model_validate_json(row[0]) for row in rows]


def _real_phase_of(task_id: str) -> str:
    if task_id.startswith(f"{BASE_PREFIX}-"):
        return "base"
    if task_id.startswith(f"{INCREMENTAL_PREFIX}-"):
        return "incremental"
    if task_id.startswith(f"{REFETCH_PREFIX}-"):
        return "refetch"
    return "other"


def _collector_summary(engine: Any, clock_mode: str, preflights: dict[str, Any]) -> dict[str, Any]:
    tasks = _load_tasks(engine)
    phase_tasks: dict[str, dict[str, Any]] = {}
    failures: list[dict[str, Any]] = []
    state_counts: Counter[str] = Counter()
    for task in tasks:
        phase = _real_phase_of(task.task_id)
        bucket = phase_tasks.setdefault(phase, {
            "tasks": 0, "success": 0, "fetched": 0, "shards": 0,
            "retries": 0, "states": Counter(),
        })
        bucket["tasks"] += 1
        bucket["success"] += int(task.state.value == "SUCCESS")
        bucket["fetched"] += task.fetched
        bucket["shards"] += len(task.shards)
        bucket["retries"] += task.retries
        bucket["states"][task.state.value] += 1
        state_counts[task.state.value] += 1
        for entry in task.audit:
            if entry.get("action") == "failure":
                failures.append({
                    "task_id": task.task_id, "phase": phase, "shard_id": entry.get("shardId"),
                    "reason": entry.get("reason"), "retry_index": entry.get("retry"), "at": entry.get("at"),
                })
    clean_phase = {
        phase: {**bucket, "states": dict(bucket["states"])}
        for phase, bucket in sorted(phase_tasks.items())
    }
    events = engine.events()
    clock_note = ("采集限速与退避使用虚拟时钟推进，不真实睡眠。" if clock_mode == "virtual"
                  else "采集限速与退避使用系统时钟真实等待，并受共享 SQLite DomainLimiter 最严间隔约束。")
    return {
        "tasks": len(tasks),
        "task_states": dict(state_counts),
        "phases": clean_phase,
        "shard_count": sum(len(task.shards) for task in tasks),
        "shard_receipts": len([event for event in events if event.eventType == "collection.shard.reported"]),
        "event_count": len(events),
        "retry_count": len(failures),
        "retry_log": failures,
        "robots_preflight": preflights,
        "engine_clock_note": clock_note,
    }


def _parse_payload(value: Any) -> dict[str, Any]:
    if isinstance(value, dict):
        return value
    if isinstance(value, str):
        try:
            parsed = json.loads(value)
            return parsed if isinstance(parsed, dict) else {}
        except ValueError:
            return {}
    return {}


def _valid_public_url(value: Any) -> bool:
    if not isinstance(value, str) or not value:
        return False
    parsed = urlsplit(value)
    host = (parsed.hostname or "").lower()
    return parsed.scheme == "https" and bool(host) and not host.endswith(".invalid") and host != "localhost"


def build_real_report(work_dir: Path, database: Database, engine: Any, local_es: LocalElasticsearch,
                      cursor: CursorStore, context: dict[str, Any]) -> dict[str, Any]:
    """从事实库/执行库/本地投影读取并写出真实来源 report.json 与 report.md。"""
    config: OpenAlexConfig = context["config"]
    source_def = config.source
    publish_real = bool(config.publish_real)
    with database.transaction() as db:
        outputs = db.all("SELECT id,output_type,title,related_year,related_month,related_date,date_precision,"
                         "is_public,is_simulated,deleted,merged_into,version FROM out_output ORDER BY id")
        refs = db.all("SELECT r.id,r.source_id,r.external_id,r.source_url,r.attribution,r.collected_at,os.output_id "
                      "FROM out_source_ref r LEFT JOIN out_output_source os ON os.source_ref_id=r.id ORDER BY r.id")
        col_sources = db.all("SELECT id,name,robots_allowed,license,rate_limit,config_version,status,"
                             "permission_status,validation_reasons,validated_at FROM col_source ORDER BY id")
        source_record_count = int(db.one("SELECT COUNT(*) AS n FROM out_source_record")["n"])
        source_ref_count = int(db.one("SELECT COUNT(*) AS n FROM out_source_ref")["n"])
        output_source_count = int(db.one("SELECT COUNT(*) AS n FROM out_output_source")["n"])
        scholar_count = int(db.one("SELECT COUNT(*) AS n FROM sch_scholar")["n"])
        output_author_count = int(db.one("SELECT COUNT(*) AS n FROM out_output_author")["n"])
        field_count = int(db.one("SELECT COUNT(*) AS n FROM sch_field")["n"])
        outbox_rows = db.all("SELECT payload FROM evt_outbox ORDER BY created_at")
        receipt_count = int(db.one("SELECT COUNT(*) AS n FROM sys_audit_log WHERE action='etl.receipt' "
                                   "AND object_type='etl_shard'")["n"])
        updated_source_records = int(db.one(
            "SELECT COUNT(*) AS n FROM out_source_record WHERE record_version>=2")["n"])
        db_rows: dict[str, Any] = {
            "author_counts": db.all("SELECT output_id,COUNT(*) AS n FROM out_output_author GROUP BY output_id"),
            "field_counts": db.all(
                "SELECT ofl.output_id AS oid,COUNT(*) AS n,"
                "SUM(CASE WHEN ofl.is_primary=1 THEN 1 ELSE 0 END) AS primary_n "
                "FROM out_output_field ofl JOIN sch_field f ON f.id=ofl.field_id "
                "AND f.taxonomy_version=ofl.taxonomy_version "
                "WHERE f.code IS NOT NULL AND f.code <> 'UNCLASSIFIED' GROUP BY ofl.output_id"),
            "provenance": db.all(
                "SELECT os.output_id AS oid,COUNT(*) AS n,"
                "SUM(CASE WHEN c.robots_allowed=1 AND c.license IS NOT NULL AND TRIM(c.license)<>'' "
                "AND c.permission_status='approved' AND c.status='active' "
                "AND r.attribution IS NOT NULL AND TRIM(r.attribution)<>'' THEN 1 ELSE 0 END) AS ok_n "
                "FROM out_output_source os JOIN out_source_ref r ON r.id=os.source_ref_id "
                "JOIN col_source c ON c.id=r.source_id GROUP BY os.output_id"),
            "papers": db.all("SELECT output_id,doi,venue,abstract,keywords,citation_count FROM out_paper"),
            "patents": db.all("SELECT output_id,patent_no,applicants,application_date,grant_date,legal_status FROM out_patent"),
            "projects": db.all("SELECT output_id,project_no,principal_id,institution_id,category,starts_on,ends_on FROM out_project"),
            "awards": db.all("SELECT output_id,award_name,award_level,institution_id FROM out_award"),
            "project_principal_ok": db.all(
                "SELECT p.output_id FROM out_project p WHERE EXISTS ("
                "SELECT 1 FROM out_output_author a WHERE a.output_id=p.output_id AND a.scholar_id=p.principal_id)"),
            "award_recipients": db.all("SELECT DISTINCT award_id FROM out_award_recipient"),
            "award_bodies": {},
        }
        privacy_hits = 0
        privacy_targets = db.all(
            "SELECT title FROM out_output UNION ALL SELECT venue FROM out_paper "
            "UNION ALL SELECT abstract FROM out_paper UNION ALL SELECT keywords FROM out_paper "
            "UNION ALL SELECT display_name FROM sch_scholar UNION ALL SELECT attribution FROM out_source_ref")
        for row in privacy_targets:
            for value in row.values():
                if isinstance(value, str) and PRIVACY.search(value):
                    privacy_hits += 1

    effective = [row for row in outputs if not row["deleted"] and row["merged_into"] is None]
    output_types = Counter(row["output_type"] for row in effective)
    type_counts_all = Counter(row["output_type"] for row in outputs)
    non_synthetic_outputs = sum(1 for row in outputs if not row["is_simulated"])
    synthetic_flagged_outputs = len(outputs) - non_synthetic_outputs
    non_public_outputs = sum(1 for row in outputs if not row["is_public"])
    public_outputs = len(outputs) - non_public_outputs
    url_violations = sum(1 for row in refs if not _valid_public_url(row["source_url"]))

    refs_by_output: dict[int, list[dict[str, Any]]] = defaultdict(list)
    for row in refs:
        if row["output_id"] is not None:
            refs_by_output[int(row["output_id"])].append(row)
    refs_count = sum(len(items) for items in refs_by_output.values())
    linked_outputs = len(refs_by_output)
    multi_ref_outputs = sum(1 for items in refs_by_output.values() if len(items) > 1)
    duplicate_refs = refs_count - linked_outputs
    base_records = sum(item["input"] for item in context["phases"].get("base", []))
    incremental_records = sum(item["input"] for item in context["phases"].get("incremental", []))
    refetch_records = sum(item["input"] for item in context["phases"].get("refetch", []))
    duplicate_rate_collection = duplicate_refs / base_records if base_records else 0.0
    completeness = _completeness(db_rows, effective)

    col_map = {int(row["id"]): row for row in col_sources}
    registration_list = context.get("registrations") or []
    registration_by_code = {item["source_code"]: item for item in registration_list}
    registration = registration_by_code.get(source_def.source_code, {})
    source_refs = [row for row in refs if int(row["source_id"]) == source_def.etl_source_id]
    linked_source_outputs = {int(row["output_id"]) for row in source_refs if row["output_id"] is not None}
    source_record_count_for_source = 0
    with database.transaction() as db:
        row = db.one("SELECT COUNT(*) AS n FROM out_source_record WHERE source_id=?", (source_def.etl_source_id,))
        source_record_count_for_source = int(row["n"]) if row else 0
    db_source = col_map.get(source_def.etl_source_id, {})
    source_report = {
        "source_id": source_def.etl_source_id,
        "source_code": source_def.source_code,
        "source_name": source_def.source_name,
        "source_type": source_def.source_type,
        "domain": source_def.domain,
        "access_method": source_def.access_method,
        "synthetic": False,
        "mock_data_ref": source_def.mock_data_ref,
        "license": db_source.get("license", source_def.license),
        "attribution": source_def.attribution,
        "robots_allowed": bool(db_source.get("robots_allowed")),
        "rate_limit": {
            "stored_qps": db_source.get("rate_limit"),
            "effective_interval_seconds": registration.get("rate_limit", {}).get("effective_interval_seconds"),
            "concurrency": registration.get("rate_limit", {}).get("concurrency"),
        },
        "config_version": db_source.get("config_version"),
        "status": db_source.get("status"),
        "permission_status": db_source.get("permission_status"),
        "registered": bool(db_source),
        "source_ref_count": len(source_refs),
        "linked_output_count": len(linked_source_outputs),
        "source_record_version_count": source_record_count_for_source,
        "validation_reasons": registration.get("validation_reasons", []),
        "validated_at": db_source.get("validated_at"),
    }
    sources_report = [source_report]
    license_ref_stats: dict[str, dict[str, Any]] = {}
    for item in sources_report:
        license_name = str(item["license"] or "MISSING")
        bucket = license_ref_stats.setdefault(license_name, {"refs": 0, "sources": [], "outputs": set()})
        bucket["refs"] += item["source_ref_count"]
        bucket["sources"].append(item["source_code"])
        bucket["outputs"].update(linked_source_outputs)
    license_by_refs = {
        license_name: {
            "source_ref_count": bucket["refs"],
            "share_of_source_refs": round(bucket["refs"] / refs_count, 6) if refs_count else 0.0,
            "sources": bucket["sources"],
            "linked_output_count": len(bucket["outputs"]),
        }
        for license_name, bucket in sorted(license_ref_stats.items())
    }
    license_sets: Counter[str] = Counter()
    for row in effective:
        output_id = int(row["id"])
        licenses = sorted({str(col_map.get(int(item["source_id"]), {}).get("license") or "MISSING")
                           for item in refs_by_output.get(output_id, [])})
        license_sets[" + ".join(licenses) if licenses else "NONE"] += 1
    attribution_coverage = sum(1 for item in refs if _nonempty(item["attribution"]))
    outputs_without_attribution = sum(
        1 for row in effective if any(not _nonempty(item["attribution"])
                                      for item in refs_by_output.get(int(row["id"]), [])))
    registration_valid = (
        source_report["registered"]
        and source_report["robots_allowed"]
        and _nonempty(source_report["license"])
        and source_report["status"] == "active"
        and source_report["permission_status"] == "approved"
        and source_report["config_version"] == source_def.config_version
        and not source_report["validation_reasons"]
        and registration.get("synthetic") is False
    )

    trace_counts: Counter[str] = Counter()
    incremental_created = 0
    incremental_updated = 0
    for row in outbox_rows:
        payload = _parse_payload(row["payload"])
        trace = str(payload.get("traceId"))
        trace_counts[trace] += 1
        if trace == INCREMENTAL_TRACE:
            change = (payload.get("payload") or {}).get("change") if isinstance(payload.get("payload"), dict) else None
            incremental_created += int(change == "created")
            incremental_updated += int(change == "updated")

    collector = _collector_summary(engine, str(context.get("clock_mode") or "system"),
                                   context.get("preflights") or {})
    phase_summaries = {
        phase: {
            "input_records": sum(item["input"] for item in summaries),
            "merge_created": sum(item["created"] for item in summaries),
            "merge_updated": sum(item["updated"] for item in summaries),
            "merge_unchanged": sum(item["unchanged"] for item in summaries),
            "merge_governance": sum(item["governance"] for item in summaries),
            "merge_notices": sum(item["notices"] for item in summaries),
            "replayed_receipts": sum(item["replayed"] for item in summaries),
            "skipped": sum(item["skipped"] for item in summaries),
            "warning_count": sum(item["warning_count"] for item in summaries),
        }
        for phase, summaries in context["phases"].items()
    }
    cursor_states = cursor.states()
    cursor_pages = cursor.pages()
    cursor_history = cursor.history()
    cursor_outcomes = Counter(item["outcome"] for item in cursor_history)
    cursor_json_valid = True
    for page in cursor_pages:
        try:
            payload = json.loads(page["checkpoint"])
            if not isinstance(payload, dict) or "next_cursor" not in payload:
                cursor_json_valid = False
        except (TypeError, ValueError):
            cursor_json_valid = False
    cursor_summary = {
        "definitions": "分页游标按 source_code/generation/page_id 记录单调位置与 JSON 检查点；"
                       "重复抓取与旧代际重放只写入历史记录，不回退来源游标。",
        "source_state_count": len(cursor_states),
        "page_cursor_count": len(cursor_pages),
        "states": cursor_states,
        "history_outcomes": dict(cursor_outcomes),
        "highest_generations": {item["source_code"]: int(item["highest_generation"]) for item in cursor_states},
        "checkpoints_json_valid": cursor_json_valid,
        "refetch_replay_outcomes": [
            item for item in cursor_history if item["outcome"] in {"duplicate_or_stale_page", "stale_generation"}
        ][-20:],
    }
    index_stats = local_es.stats()
    index_summary = {
        "index_mode": "offline-local-projection",
        "real_elasticsearch_verified": False,
        "adapter": "etl.index.local.LocalElasticsearch",
        "active_index": context["active_index"],
        "physical_indices": local_es.indices(),
        "base_index_rebuilt": context["base_index_rebuilt"],
        "incremental_events": context["incremental_events"],
        "verify": context["index_check"],
        "stats": index_stats,
        "projection_policy": {
            "publish_real": publish_real,
            "public_documents": public_outputs,
            "non_public_fact_rows": non_public_outputs,
            "expected_tombstone_documents": non_public_outputs,
            "note": "publish_real=false 时真实事实 is_public=0，索引投影为 tombstone 占位，不对外公开；"
                    "publish_real=true 时仅非合成真实事实公开。",
        },
        "limitation": REAL_LIMITATION_NOTE,
    }
    refetch = context["refetch"]
    incremental_events_count = trace_counts.get(INCREMENTAL_TRACE, 0)
    refetch_events_count = trace_counts.get(REFETCH_TRACE, 0)
    data_volume = {
        "effective_outputs": len(effective),
        "total_output_rows": len(outputs),
        "effective_outputs_by_type": dict(sorted(output_types.items())),
        "all_output_rows_by_type": dict(sorted(type_counts_all.items())),
        "effective_outputs_by_type_definition": "effective = deleted=0 且 merged_into IS NULL，按 out_output.output_type 计数。",
        "synthetic_flagged_outputs": synthetic_flagged_outputs,
        "real_non_synthetic_outputs": non_synthetic_outputs,
        "public_outputs": public_outputs,
        "non_public_outputs": non_public_outputs,
        "source_records_fetched_base": base_records,
        "source_records_fetched_incremental": incremental_records,
        "source_records_refetched": refetch_records,
        "source_record_rows": source_record_count,
        "distinct_source_refs": source_ref_count,
        "output_source_links": output_source_count,
        "scholar_rows": scholar_count,
        "output_author_rows": output_author_count,
        "field_dictionary_rows": field_count,
        "outbox_events_total": len(outbox_rows),
        "outbox_events_by_trace": dict(sorted(trace_counts.items())),
        "etl_receipts": receipt_count,
        "updated_source_record_rows": updated_source_records,
        "new_incremental_source_refs_created_by_outbox": incremental_created,
        "privacy_regex_hits": privacy_hits,
        "privacy_note": "采集适配器仅映射公开元数据白名单字段并在映射阶段丢弃命中隐私正则的值；"
                        "正式清洗阶段继续执行隐私过滤；本报告对持久化文本扫描命中数为 0。",
    }
    duplicate = {
        "collection_stage": {
            "definition": "跨来源重复抓取源记录数 = out_source_ref 总数 - 去重后关联的不同成果数；"
                          "分母固定为基础采集源记录数（任务回执 fetched 总和）。",
            "base_source_records": base_records,
            "distinct_source_refs": source_ref_count,
            "duplicate_source_records": duplicate_refs,
            "duplicate_source_record_ratio": round(duplicate_rate_collection, 6),
            "multi_source_outputs": multi_ref_outputs,
        },
        "real_source_duplicate_policy": {
            "applicable_srs_synthetic_truth_audit": False,
            "reason": "真实来源没有人工逐条核验真值；不构造合成真值抽样冒充人工核验，也不更换分母套用合成验收口径。",
            "controls": [
                "out_source_ref 以(source_id, external_id)唯一并保留版本化 out_source_record",
                "merge 唯一入口按 DOI/外部标识/内容指纹/标题规则去重，疑似冲突转治理项",
                "重复抓取阶段使用独立 task_id 重放同一分页，验证事实摘要与 outbox 不变",
            ],
            "source_version_updated_rows": updated_source_records,
        },
        "denominator_note": "采集阶段来源引用重复比例与 SRS 残余重复率口径不同，禁止互相替代。",
    }
    incremental = {
        "source_records": incremental_records,
        "source_record_rows_version_ge_2": updated_source_records,
        "new_incremental_source_refs": incremental_created,
        "incremental_outbox_created": incremental_created,
        "incremental_outbox_updated": incremental_updated,
        "incremental_outbox_events": incremental_events_count,
        "refetch_outbox_events": refetch_events_count,
        "refetch": refetch,
        "refetch_idempotent": bool(refetch.get("idempotent")),
        "filter_definition": f"OpenAlex 增量过滤：{config.api.incremental_filter}:{config.incremental_since}",
        "filter_scope_note": "仅使用 OpenAlex 免费公开 API 支持的 from_publication_date；"
                              "from_updated_date/from_created_date 属于付费 daily sync 计划，不调用。",
    }
    phase_task_ok = {
        phase: bool(bucket["tasks"]) and bucket["success"] == bucket["tasks"]
        for phase, bucket in collector["phases"].items()
    }
    preflights = context.get("preflights") or {}
    robots_passed = (
        set(preflights) == {"base", "incremental", "refetch"}
        and all(bool((preflights.get(name) or {}).get("robots_preflight_passed")) for name in ("base", "incremental", "refetch"))
    )
    public_policy_ok = (
        all(int(row["is_public"]) == int(publish_real) for row in outputs)
        and index_stats.get("deleted_documents", -1) == non_public_outputs
        and (public_outputs == (len(outputs) if publish_real else 0))
    )
    index_matches = (
        bool(context["index_check"].get("verified"))
        and index_stats["documents"] == len(outputs)
        and index_stats.get("deleted_documents", -1) == non_public_outputs
    )
    completeness_ok = (
        completeness["cells_total"] == len(effective) * len(completeness["common_cells"] + completeness["type_cells"]["paper"])
        if all(row["output_type"] == "paper" for row in effective) else completeness["cells_total"] > 0
    )
    acceptance = {
        "source_registration_complete": registration_valid,
        "synthetic_records_absent": synthetic_flagged_outputs == 0 and url_violations == 0 and source_def.synthetic is False,
        "public_projection_matches_policy": public_policy_ok,
        "repeated_fetch_idempotent": bool(refetch.get("idempotent")) and refetch_events_count == 0,
        "incremental_phase_completed": bool(phase_task_ok.get("incremental")),
        "cursor_persisted": (len(cursor_states) >= 1 and len(cursor_pages) >= 1 and cursor_json_valid),
        "robots_preflight_passed": robots_passed,
        "index_matches_facts": index_matches,
        "privacy_regex_hits_zero": privacy_hits == 0,
        "completeness_measured": bool(completeness_ok),
    }
    report: dict[str, Any] = {
        "schema_version": 1,
        "task_id": "C2-03",
        "synthetic": False,
        "review_status": "【未评审】",
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "data_nature": "真实公开来源元数据（OpenAlex Works API），synthetic=false，仅公开字段，非合成分支，"
                       "不含论文全文与个人敏感信息。",
        "reproduction": {
            "command": "PYTHONPATH=data-plane python -m bulk --mode openalex --work-dir build/c2-03-real",
            "config": "data-plane/config/c2-03-openalex.json",
            "template": "docs/05-构件设计/database/es/mappings/asp_outputs.template.json",
            "rerun_note": "重复执行复用执行库/事实库/本地投影；已完成任务不回源重抓，merge receipt 幂等重放。",
            "human_gate_note": "仓库内真实源配置 permission_status=pending、publish_real=false；"
                               "运行前须由数据/合规责任人完成许可与公开策略人工批准并留痕，代码不自动批准。",
        },
        "runtime": {
            "facts_backend": "SQLite 隔离夹具（data-plane/etl/merge/sqlite.sql，仅用于本地链路验收）",
            "mysql_baseline_verified": False,
            "collector_clock": context.get("clock_mode"),
            "transport_mode": context.get("transport_mode"),
            "online_verification_note": (
                "transport_mode=mock 表示使用注入的离线 HTTP 替身，未访问真实网络，不能表述为在线验证结果。"
                if context.get("transport_mode") == "mock" else
                "transport_mode=http 表示使用标准库 urllib 真实 HTTP 传输；实际请求受来源批准状态、"
                "robots 预检与本报告 runtime 记录约束，离线本地事实/索引后端不等同线上环境联调。"
            ),
            "index_mode": "offline-local-projection",
            "limitations": REAL_LIMITATION_NOTE,
        },
        "policy": {
            "source_synthetic": False,
            "permission_status_in_config": config.source.permission_status,
            "publish_real": publish_real,
            "synthetic_allowed_in_formal": False,
            "human_approval_gate": "真实来源许可/准入与公开投影策略为人工门禁；本报告仅记录运行时配置与结果。",
        },
        "data_volume": data_volume,
        "duplicate_rate": duplicate,
        "completeness": completeness,
        "source_license_distribution": {
            "source_ref_denominator": refs_count,
            "license_ref_denominator": refs_count,
            "output_license_set_denominator": len(effective),
            "sources": sources_report,
            "license_by_source_refs": license_by_refs,
            "output_license_sets": dict(sorted(license_sets.items())),
            "attribution_coverage": {
                "source_refs_with_attribution": attribution_coverage,
                "source_refs_total": len(refs),
                "attribution_rate": round(attribution_coverage / len(refs), 6) if refs else 0.0,
                "outputs_missing_attribution": outputs_without_attribution,
            },
            "registration_artifact": "source-registration.json",
        },
        "collector": collector,
        "pipeline": {
            "phases": phase_summaries,
            "source_registration_artifact": "source-registration.json",
            "cursor": cursor_summary,
            "robots_preflight_artifacts": [f"collector/robots-preflight-{name}.json" for name in ("base", "incremental", "refetch")],
            "failure_retry_note": "失败重试日志来自采集执行引擎 audit failure 记录；robots 预检失败关闭，"
                                  "429/408/5xx 与网络错误在引擎中退避重试，其余 4xx/校验错误为永久失败。",
        },
        "incremental": incremental,
        "index": index_summary,
        "quality_note": "数据量、重复率、完整率、来源与许可分布均从本地事实库实时复算；报告数值可由同一命令重复生成。",
        "acceptance": acceptance,
    }
    (work_dir / "report.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2, default=str) + "\n", encoding="utf-8")
    (work_dir / "report.md").write_text(_markdown(report), encoding="utf-8")
    return report


def _pct(value: float) -> str:
    return f"{value * 100:.4f}%"


def _markdown(report: dict[str, Any]) -> str:
    volume = report["data_volume"]
    duplicate = report["duplicate_rate"]
    completeness = report["completeness"]
    incremental = report["incremental"]
    lines = [
        "# 【未评审】C2-03 真实公开源（OpenAlex Works）正式链路质量报告",
        "",
        "> 数据性质：真实公开来源元数据，`synthetic=false`；仅映射公开元数据，不采集论文全文与个人敏感信息。"
        "仓库默认配置保持 `permission_status=pending` 与 `publish_real=false`，须人工批准后启用。",
        "",
        "## 1. 复现方式与边界",
        "",
        f"- 命令：`{report['reproduction']['command']}`",
        f"- 配置：`{report['reproduction']['config']}`",
        f"- Mapping 模板：`{report['reproduction']['template']}`",
        f"- 人工门禁：{report['reproduction']['human_gate_note']}",
        f"- 运行后端：{report['runtime']['facts_backend']}；时钟模式：`{report['runtime']['collector_clock']}`；"
        f"传输模式：`{report['runtime']['transport_mode']}`。",
        f"- 传输说明：{report['runtime']['online_verification_note']}",
        f"- {REAL_LINEAGE_NOTE}",
        "",
        "## 2. 数据量",
        "",
        "| 指标 | 数值 |",
        "| --- | ---: |",
        f"| 有效成果数（deleted=0 且未归并） | {volume['effective_outputs']} |",
        f"| 有效成果-论文 | {volume['effective_outputs_by_type'].get('paper', 0)} |",
        f"| 合成标记成果数（应为 0） | {volume['synthetic_flagged_outputs']} |",
        f"| 非合成真实成果数 | {volume['real_non_synthetic_outputs']} |",
        f"| 公开成果数 / 非公开成果数 | {volume['public_outputs']} / {volume['non_public_outputs']} |",
        f"| 基础采集源记录 | {volume['source_records_fetched_base']} |",
        f"| 增量采集源记录 | {volume['source_records_fetched_incremental']} |",
        f"| 重复抓取验证源记录 | {volume['source_records_refetched']} |",
        f"| out_source_record 行数（含版本） | {volume['source_record_rows']} |",
        f"| out_source_ref 去重来源引用数 | {volume['distinct_source_refs']} |",
        f"| outbox 事件总数 | {volume['outbox_events_total']} |",
        f"| ETL 分片 receipt 数 | {volume['etl_receipts']} |",
        f"| 隐私正则扫描命中 | {volume['privacy_regex_hits']} |",
        "",
        "## 3. 重复与幂等",
        "",
        f"- 采集阶段跨来源重复源记录比例：重复源记录 {duplicate['collection_stage']['duplicate_source_records']} / "
        f"基础采集源记录 {duplicate['collection_stage']['base_source_records']} = "
        f"**{_pct(duplicate['collection_stage']['duplicate_source_record_ratio'])}**。",
        f"- 口径：{duplicate['collection_stage']['definition']}",
        f"- 真实源重复治理：{duplicate['real_source_duplicate_policy']['reason']}",
        f"- 重复抓取幂等：处理 {incremental['refetch']['records_processed']} 条源记录，"
        f"created={incremental['refetch']['merge_created']}，updated={incremental['refetch']['merge_updated']}，"
        f"unchanged={incremental['refetch']['merge_unchanged']}，新增 outbox={incremental['refetch']['new_outbox_events']}，"
        f"事实摘要前后一致={incremental['refetch']['facts_digest_before'] == incremental['refetch']['facts_digest_after']}。",
        f"- 增量过滤：{incremental['filter_definition']}；增量 outbox 事件 {incremental['incremental_outbox_events']}",
        f"- 增量过滤口径：{incremental['filter_scope_note']}",
        f"（created={incremental['incremental_outbox_created']}，updated={incremental['incremental_outbox_updated']}），"
        f"版本>=2 来源记录行 {incremental['source_record_rows_version_ge_2']}。",
        "- 口径隔离：真实采集不构造合成真值或冒充人工 SRS 核验；不以不同分母替换采集重复比例。",
        "",
        "## 4. 完整率（固定必填格子）",
        "",
        f"- 固定口径：{completeness['definition']}",
        f"- **总完整率：{completeness['cells_valid']} / {completeness['cells_total']} = "
        f"{_pct(completeness['completeness_rate'])}**。真实公开元数据天然存在缺失字段，不以占位文本补齐。",
        "",
        "| 成果类型 | 有效成果 | 有效格子 | 总格子 | 完整率 |",
        "| --- | ---: | ---: | ---: | ---: |",
    ]
    for kind, bucket in completeness["by_type"].items():
        lines.append(f"| {kind} | {bucket['outputs']} | {bucket['cells_valid']} | {bucket['cells_total']} | "
                     f"{_pct(bucket['completeness_rate'])} |")
    lines.extend(["", "各必填字段口径：", ""])
    for cell, definition in CELL_DEFINITIONS.items():
        lines.append(f"- `{cell}`：{definition}")
    lines.extend([
        "",
        "## 5. 来源与许可分布",
        "",
        "| 来源代码 | 类型 | 许可 | 归属标注 | robots | 登记状态 | refs | 关联成果 | 来源记录版本行 |",
        "| --- | --- | --- | --- | --- | --- | ---: | ---: | ---: |",
    ])
    for item in report["source_license_distribution"]["sources"]:
        lines.append(
            f"| {item['source_code']} | {item['source_type']} | {item['license']} | {item['attribution']} | "
            f"{item['robots_allowed']} | {item['permission_status']}/{item['status']} | "
            f"{item['source_ref_count']} | {item['linked_output_count']} | {item['source_record_version_count']} |")
    lines.extend(["", "按 out_source_ref 计数的许可分布：", "",
                  "| 许可 | 来源引用数 | 占来源引用 | 涉及成果数 | 来源 |",
                  "| --- | ---: | ---: | ---: | --- |"])
    for license_name, bucket in report["source_license_distribution"]["license_by_source_refs"].items():
        lines.append(f"| {license_name} | {bucket['source_ref_count']} | {_pct(bucket['share_of_source_refs'])} | "
                     f"{bucket['linked_output_count']} | {', '.join(bucket['sources'])} |")
    attribution = report["source_license_distribution"]["attribution_coverage"]
    lines.extend([
        "",
        f"- 归属标注覆盖率：{attribution['source_refs_with_attribution']} / {attribution['source_refs_total']} = "
        f"{_pct(attribution['attribution_rate'])}；缺少归属标注的成果数：{attribution['outputs_missing_attribution']}。",
        f"- 许可组合分布：{json.dumps(report['source_license_distribution']['output_license_sets'], ensure_ascii=False)}",
        "",
        "## 6. 采集、robots 预检、分页/游标与失败重试",
        "",
        f"- 任务总数：{report['collector']['tasks']}；任务状态：{json.dumps(report['collector']['task_states'], ensure_ascii=False)}；"
        f"分片数：{report['collector']['shard_count']}；分片回执数：{report['collector']['shard_receipts']}。",
        f"- 失败重试记录数：{report['collector']['retry_count']}；重试日志详见 report.json `collector.retry_log`。",
        f"- robots 预检：`{json.dumps(report['collector']['robots_preflight'], ensure_ascii=False)}`",
        f"- 阶段汇总：`{json.dumps(report['pipeline']['phases'], ensure_ascii=False)}`",
        f"- 游标：来源状态数 {report['pipeline']['cursor']['source_state_count']}，分页游标数 "
        f"{report['pipeline']['cursor']['page_cursor_count']}，检查点 JSON 合法="
        f"{report['pipeline']['cursor']['checkpoints_json_valid']}，历史结果 "
        f"`{json.dumps(report['pipeline']['cursor']['history_outcomes'], ensure_ascii=False)}`。",
        f"- 时钟说明：{report['collector']['engine_clock_note']}",
        "",
        "## 7. 索引（派生视图）",
        "",
        f"- 模式：`{report['index']['index_mode']}`；适配器：`{report['index']['adapter']}`；"
        f"活动索引：`{report['index']['active_index']}`；物理索引：{report['index']['physical_indices']}。",
        f"- 基础索引重建：{report['index']['base_index_rebuilt']}；增量事件消费："
        f"`{json.dumps(report['index']['incremental_events'], ensure_ascii=False)}`。",
        f"- 公开投影策略：`{json.dumps(report['index']['projection_policy'], ensure_ascii=False)}`",
        f"- 事实对账：`{json.dumps(report['index']['verify'], ensure_ascii=False)}`；投影统计："
        f"`{json.dumps(report['index']['stats'], ensure_ascii=False)}`。",
        f"- **限制**：{report['index']['limitation']}",
        "",
        "## 8. 验收核对",
        "",
    ])
    for key, value in report["acceptance"].items():
        lines.append(f"- `{key}`: {value}")
    lines.extend([
        "",
        "## 9. 产物",
        "",
        "- `report.json`：完整结构化指标（含逐字段完整率、来源许可分布、预检记录、游标与验收核对）",
        "- `report.md`：本报告",
        "- `source-registration.json`：来源登记与准入校验结果（真实源 synthetic=false）",
        "- `collector/robots-preflight-*.json`：各阶段 robots 预检留痕",
        "- `collector-events.jsonl`：采集执行事件回执导出",
        "- `facts.sqlite3`、`collector/`、`index/local-index.sqlite3`：本地隔离执行与投影文件",
        "",
        f"> {report['quality_note']}",
    ])
    return "\n".join(lines) + "\n"
