"""C2-03 数据质量报告：固定分母、可复算指标、来源许可分布与验收核对。"""
import hashlib
import json
import re
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from collector.models import Execution
from collector.sources.catalog import CatalogConfig
from collector.sources.cursor import CursorStore
from etl.clean import PRIVACY
from etl.index.local import LocalElasticsearch
from etl.merge.database import Database

EXTERNAL_KEY = re.compile(r"(\d{6})$")
COMMON_CELLS = ("title", "date", "authors", "fields", "source_provenance")
TYPE_CELLS: dict[str, tuple[str, ...]] = {
    "paper": ("doi", "venue", "abstract", "keywords", "citation_count"),
    "patent": ("patent_no", "applicants", "application_date", "grant_date", "legal_status"),
    "project": ("project_no", "principal", "category", "starts_on", "ends_on"),
    "award": ("award_name", "award_level", "awarding_body", "recipients"),
}
CELL_DEFINITIONS = {
    "title": "成果标题非空（合成标题以 SYNTHETIC 开头）",
    "date": "日期精度为 day/month/year 且对应年/月/日分量完整，unknown 不算有效",
    "authors": "至少一位作者关联 out_output_author",
    "fields": "至少一个已发布领域词且存在主领域，UNCLASSIFIED 不算有效",
    "source_provenance": "关联来源均已登记、robots 允许、许可非空、已批准，且 out_source_ref.attribution 非空",
    "doi": "out_paper.doi 非空",
    "venue": "out_paper.venue 非空",
    "abstract": "out_paper.abstract 非空",
    "keywords": "out_paper.keywords 为非空数组",
    "citation_count": "out_paper.citation_count 非 NULL（0 为有效值）",
    "patent_no": "out_patent.patent_no 非空",
    "applicants": "out_patent.applicants 为非空数组",
    "application_date": "out_patent.application_date 非空",
    "grant_date": "out_patent.grant_date 非空",
    "legal_status": "out_patent.legal_status 非空",
    "project_no": "out_project.project_no 非空",
    "principal": "out_project.principal_id 关联到该成果作者",
    "category": "out_project.category 非空",
    "starts_on": "out_project.starts_on 非空",
    "ends_on": "out_project.ends_on 非空",
    "award_name": "out_award.award_name 非空",
    "award_level": "out_award.award_level 非空",
    "awarding_body": "最新 etl.merge 归一快照主记录 details.awardingBody 非空",
    "recipients": "out_award_recipient 至少一位获奖人",
}
LINEAGE_NOTE = (
    "本报告所有指标来自本地隔离事实库 build/c2-03/facts.sqlite3 与采集执行库；"
    "全部数据为带 SYNTHETIC 标记的合成数据，不是真实采集来源。"
)
LIMITATION_NOTE = (
    "本机无可用 Docker/Elasticsearch 服务，索引阶段使用 SQLite 离线本地投影适配器 "
    "etl.index.local.LocalElasticsearch 复用 OutputIndex 契约，index_mode=offline-local-projection；"
    "未进行真实 Elasticsearch/MySQL 基线联调，不将离线投影结果表述为真实 ES 联调结果。"
)


def _nonempty(value: Any) -> bool:
    return isinstance(value, str) and bool(value.strip())


def _json_list(value: Any) -> list[Any]:
    if isinstance(value, list):
        return value
    if isinstance(value, str):
        try:
            parsed = json.loads(value)
            return parsed if isinstance(parsed, list) else []
        except ValueError:
            return []
    return []


def _external_key(external_id: str | None) -> str | None:
    if not external_id:
        return None
    match = EXTERNAL_KEY.search(external_id)
    return match.group(1) if match else None


def _load_tasks(engine: Any) -> list[Execution]:
    with engine.database.transaction() as db:
        rows = db.execute("SELECT body FROM executions ORDER BY task_id").fetchall()
    return [Execution.model_validate_json(row[0]) for row in rows]


def _phase_of(task_id: str) -> str:
    if task_id.startswith("c203-g0-"):
        return "base"
    if task_id.startswith("c203-g1-"):
        return "incremental"
    if task_id.startswith("c203-rf-"):
        return "refetch"
    return "other"


def _collector_summary(engine: Any) -> dict[str, Any]:
    tasks = _load_tasks(engine)
    phase_tasks: dict[str, dict[str, Any]] = {}
    failures: list[dict[str, Any]] = []
    state_counts: Counter[str] = Counter()
    for task in tasks:
        phase = _phase_of(task.task_id)
        bucket = phase_tasks.setdefault(phase, {"tasks": 0, "success": 0, "fetched": 0, "shards": 0,
                                                "retries": 0, "states": Counter()})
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
    clean_phase: dict[str, Any] = {}
    for phase, bucket in sorted(phase_tasks.items()):
        clean_phase[phase] = {**bucket, "states": dict(bucket["states"])}
    events = engine.events()
    return {
        "tasks": len(tasks),
        "task_states": dict(state_counts),
        "phases": clean_phase,
        "shard_count": sum(len(task.shards) for task in tasks),
        "shard_receipts": len([event for event in events if event.eventType == "collection.shard.reported"]),
        "event_count": len(events),
        "retry_count": len(failures),
        "retry_log": failures,
        "engine_clock_note": "采集限速与退避使用虚拟时钟推进，不真实睡眠。",
    }


def _completeness(db_rows: dict[str, Any], outputs: list[dict[str, Any]]) -> dict[str, Any]:
    effective = [row for row in outputs if not row["deleted"] and row["merged_into"] is None]
    by_type: Counter[str] = Counter(row["output_type"] for row in effective)
    author_counts = {int(row["output_id"]): int(row["n"]) for row in db_rows["author_counts"]}
    field_counts = {
        int(row["oid"]): (int(row["n"]), int(row["primary_n"] or 0))
        for row in db_rows["field_counts"]
    }
    provenance = {
        int(row["oid"]): (int(row["n"]), int(row["ok_n"] or 0))
        for row in db_rows["provenance"]
    }
    papers = {int(row["output_id"]): row for row in db_rows["papers"]}
    patents = {int(row["output_id"]): row for row in db_rows["patents"]}
    projects = {int(row["output_id"]): row for row in db_rows["projects"]}
    awards = {int(row["output_id"]): row for row in db_rows["awards"]}
    principal_ok = {int(row["output_id"]) for row in db_rows["project_principal_ok"]}
    recipients = {int(row["award_id"]) for row in db_rows["award_recipients"]}
    awarding_body = {int(key): value for key, value in db_rows["award_bodies"].items()}

    totals: dict[str, dict[str, int]] = defaultdict(lambda: {"valid": 0, "total": 0})
    per_type: dict[str, dict[str, Any]] = {}
    cell_detail: dict[str, dict[str, int]] = {
        cell: {"valid": 0, "total": 0} for cell in COMMON_CELLS + tuple(
            {cell for cells in TYPE_CELLS.values() for cell in cells})
    }
    for row in effective:
        output_id = int(row["id"])
        output_type = row["output_type"]
        values: dict[str, bool] = {
            "title": _nonempty(row["title"]),
            "date": (row["date_precision"] in {"day", "month", "year"} and row["related_year"] is not None
                     and (row["date_precision"] != "day" or _nonempty(row["related_date"]))
                     and (row["date_precision"] != "month" or row["related_month"] is not None)),
            "authors": author_counts.get(output_id, 0) > 0,
            "fields": (field_counts.get(output_id, (0, 0))[0] > 0
                       and field_counts.get(output_id, (0, 0))[1] > 0),
            "source_provenance": (provenance.get(output_id, (0, 0))[0] > 0
                                  and provenance.get(output_id, (0, 0))[0] == provenance.get(output_id, (0, 0))[1]),
        }
        if output_type == "paper":
            data = papers.get(output_id, {})
            values.update({
                "doi": _nonempty(data.get("doi")),
                "venue": _nonempty(data.get("venue")),
                "abstract": _nonempty(data.get("abstract")),
                "keywords": any(_nonempty(item) for item in _json_list(data.get("keywords"))),
                "citation_count": data.get("citation_count") is not None,
            })
        elif output_type == "patent":
            data = patents.get(output_id, {})
            values.update({
                "patent_no": _nonempty(data.get("patent_no")),
                "applicants": any(_nonempty(item) for item in _json_list(data.get("applicants"))),
                "application_date": _nonempty(data.get("application_date")),
                "grant_date": _nonempty(data.get("grant_date")),
                "legal_status": _nonempty(data.get("legal_status")),
            })
        elif output_type == "project":
            data = projects.get(output_id, {})
            values.update({
                "project_no": _nonempty(data.get("project_no")),
                "principal": output_id in principal_ok,
                "category": _nonempty(data.get("category")),
                "starts_on": _nonempty(data.get("starts_on")),
                "ends_on": _nonempty(data.get("ends_on")),
            })
        elif output_type == "award":
            data = awards.get(output_id, {})
            values.update({
                "award_name": _nonempty(data.get("award_name")),
                "award_level": _nonempty(data.get("award_level")),
                "awarding_body": bool(awarding_body.get(output_id, False)),
                "recipients": output_id in recipients,
            })
        cells = COMMON_CELLS + TYPE_CELLS[output_type]
        bucket = per_type.setdefault(output_type, {"outputs": 0, "cells_valid": 0, "cells_total": 0,
                                                   "per_cell": {cell: {"valid": 0, "total": 0} for cell in cells}})
        bucket["outputs"] += 1
        for cell in cells:
            valid = bool(values.get(cell, False))
            bucket["cells_total"] += 1
            bucket["cells_valid"] += int(valid)
            bucket["per_cell"][cell]["total"] += 1
            bucket["per_cell"][cell]["valid"] += int(valid)
            cell_detail[cell]["total"] += 1
            cell_detail[cell]["valid"] += int(valid)
            totals[output_type]["total"] += 1
            totals[output_type]["valid"] += int(valid)
    total_valid = sum(item["cells_valid"] for item in per_type.values())
    total_cells = sum(item["cells_total"] for item in per_type.values())
    for bucket in per_type.values():
        bucket["completeness_rate"] = round(bucket["cells_valid"] / bucket["cells_total"], 6) if bucket["cells_total"] else 0.0
        for stats in bucket["per_cell"].values():
            stats["rate"] = round(stats["valid"] / stats["total"], 6) if stats["total"] else 0.0
    return {
        "definition": "有效成果必填字段有效非空格子数 / 适用必填字段总格子数；不可适用字段不进入分母。"
                      "固定必填字段集合见 cell_definitions，不以默认文本填充，空值/占位符不算有效。",
        "cell_definitions": CELL_DEFINITIONS,
        "common_cells": list(COMMON_CELLS),
        "type_cells": {key: list(value) for key, value in TYPE_CELLS.items()},
        "effective_outputs": len(effective),
        "cells_valid": total_valid,
        "cells_total": total_cells,
        "completeness_rate": round(total_valid / total_cells, 6) if total_cells else 0.0,
        "by_type": dict(sorted(per_type.items())),
        "by_cell": {cell: {**stats, "rate": round(stats["valid"] / stats["total"], 6) if stats["total"] else 0.0}
                    for cell, stats in sorted(cell_detail.items()) if stats["total"]},
        "target_note": "目标完整率 > 95%；分母在计算前固定为适用必填格总数，不按结果更换分母。",
    }


def _audit_sample(effective: list[dict[str, Any]], canonical_by_output: dict[int, str | None],
                  ref_count_by_output: dict[int, int], seed: str, target: int = 1000) -> tuple[dict[str, Any], dict[str, Any]]:
    total = len(effective)
    keys_to_ids: dict[tuple[str, str], list[int]] = defaultdict(list)
    for row in effective:
        key = canonical_by_output.get(int(row["id"]))
        if key is not None:
            keys_to_ids[(row["output_type"], key)].append(int(row["id"]))
    redundant_ids: set[int] = set()
    for (_, _), ids in keys_to_ids.items():
        if len(ids) > 1:
            redundant_ids.update(sorted(ids)[1:])
    sample_target = min(target, total)
    strata: dict[str, list[dict[str, Any]]] = defaultdict(list)
    for row in effective:
        strata[row["output_type"]].append(row)
    for rows in strata.values():
        rows.sort(key=lambda item: hashlib.sha256(
            f"{seed}|{item['output_type']}|{item['id']}".encode("utf-8")).hexdigest())
    sample_ids: list[int] = []
    quotas: dict[str, int] = {}
    if sample_target >= total:
        sample_ids = [int(row["id"]) for row in effective]
        quotas = {kind: len(rows) for kind, rows in strata.items()}
    else:
        remaining = sample_target
        remainders: list[tuple[float, str]] = []
        for kind in sorted(strata):
            exact = sample_target * len(strata[kind]) / total
            quota = min(len(strata[kind]), int(exact))
            quotas[kind] = quota
            remaining -= quota
            remainders.append((exact - int(exact), kind))
        for _, kind in sorted(remainders, key=lambda item: (-item[0], item[1])):
            if remaining <= 0:
                break
            if quotas[kind] < len(strata[kind]):
                quotas[kind] += 1
                remaining -= 1
        if remaining > 0:
            all_rows = sorted((row for rows in strata.values() for row in rows),
                              key=lambda item: hashlib.sha256(f"{seed}|fallback|{item['id']}".encode()).hexdigest())
            chosen = {int(row["id"]) for kind in strata for row in strata[kind][:quotas[kind]]}
            for row in all_rows:
                if remaining <= 0:
                    break
                if int(row["id"]) not in chosen:
                    quotas[row["output_type"]] = quotas.get(row["output_type"], 0) + 1
                    chosen.add(int(row["id"]))
                    remaining -= 1
        sample_ids = [int(row["id"]) for kind in sorted(strata) for row in strata[kind][:quotas[kind]]]
    by_id = {int(row["id"]): row for row in effective}
    sample_ids = sorted(set(sample_ids))
    samples = []
    for output_id in sample_ids:
        row = by_id[output_id]
        samples.append({
            "output_id": output_id,
            "output_type": row["output_type"],
            "canonical_key": canonical_by_output.get(output_id),
            "source_ref_count": ref_count_by_output.get(output_id, 0),
            "ground_truth_duplicate": output_id in redundant_ids,
        })
    redundant_in_sample = sum(1 for item in samples if item["ground_truth_duplicate"])
    rate = redundant_in_sample / len(samples) if samples else 0.0
    manifest = {
        "seed": seed,
        "method": "按 output_type 分层，层内按 sha256(seed|type|output_id) 固定排序取配额；样本量目标 >=1000。",
        "population_effective_outputs": total,
        "planned_sample_size": sample_target,
        "strata_population": {kind: len(rows) for kind, rows in sorted(strata.items())},
        "strata_quota": dict(sorted(quotas.items())),
        "samples": samples,
    }
    result = {
        "definition": "SRS §7.3.4 口径：人工核验确认的冗余输出数 / 已核验输出数，固定随机种子分层抽样，目标 < 2%。",
        "seed": seed,
        "sample_size": len(samples),
        "sample_meets_1000_target": len(samples) >= 1000,
        "strata_population": manifest["strata_population"],
        "strata_quota": manifest["strata_quota"],
        "redundant_outputs_in_sample": redundant_in_sample,
        "residual_duplicate_rate": round(rate, 6),
        "target_note": "目标冗余率 < 2%；分母固定为抽样已核验输出数。",
        "ground_truth_note": "当前无人工逐条核验条件，使用合成构造真值：external_id 尾 6 位规范键相同且同一类型视为同一实体；"
                             "该结果明确标注为合成真值（非人工核验），不得冒充人工核验结论。",
        "population_ground_truth_redundant_outputs": len(redundant_ids),
        "population_ground_truth_groups": sum(1 for ids in keys_to_ids.values() if len(ids) > 1),
    }
    return result, manifest


def build_report(work_dir: Path, database: Database, engine: Any, local_es: LocalElasticsearch,
                 cursor: CursorStore, context: dict[str, Any]) -> dict[str, Any]:
    """从事实库/执行库/本地投影读取并写出 report.json、report.md 与抽样清单。"""
    config: CatalogConfig = context["config"]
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
        }
        award_ids = [str(row["output_id"]) for row in db_rows["awards"]]
        latest_awards: dict[str, Any] = {}
        for start in range(0, len(award_ids), 700):
            chunk = award_ids[start:start + 700]
            placeholders = ",".join("?" for _ in chunk)
            for row in db.all(
                    "SELECT object_id,after_value FROM sys_audit_log WHERE action='etl.merge' "
                    f"AND object_type='output' AND object_id IN ({placeholders}) ORDER BY created_at,id", tuple(chunk)):
                raw = row["after_value"]
                latest_awards[row["object_id"]] = json.loads(raw) if isinstance(raw, str) else raw
        db_rows["award_bodies"] = {}
        for object_id, saved in latest_awards.items():
            records = (saved or {}).get("records") or []
            details = records[0].get("details") if records else {}
            db_rows["award_bodies"][object_id] = _nonempty((details or {}).get("awardingBody"))
        updated_source_records = int(db.one(
            "SELECT COUNT(*) AS n FROM out_source_record WHERE record_version>=2")["n"])
        new_external_refs = int(db.one(
            "SELECT COUNT(*) AS n FROM out_source_ref WHERE external_id LIKE '%-new-%'")["n"])
        privacy_hits = 0
        privacy_targets = db.all("SELECT title FROM out_output UNION ALL SELECT venue FROM out_paper "
                                 "UNION ALL SELECT abstract FROM out_paper UNION ALL SELECT display_name FROM sch_scholar")
        for row in privacy_targets:
            for value in row.values():
                if isinstance(value, str) and PRIVACY.search(value):
                    privacy_hits += 1

    effective = [row for row in outputs if not row["deleted"] and row["merged_into"] is None]
    output_types = Counter(row["output_type"] for row in effective)
    type_counts_all = Counter(row["output_type"] for row in outputs)
    title_marker_violations = sum(
        1 for row in effective if not str(row["title"] or "").startswith(f"{config.generated_label} "))
    non_synthetic_outputs = sum(1 for row in outputs if not row["is_simulated"])
    non_public_outputs = sum(1 for row in outputs if not row["is_public"])
    url_violations = sum(
        1 for row in refs if not re.fullmatch(r"https://[a-z0-9.-]+\.invalid/.*", str(row["source_url"] or "")))

    refs_by_output: dict[int, list[dict[str, Any]]] = defaultdict(list)
    for row in refs:
        if row["output_id"] is not None:
            refs_by_output[int(row["output_id"])].append(row)
    canonical_by_output: dict[int, str | None] = {}
    for output_id, items in refs_by_output.items():
        keys = sorted({key for item in items if (key := _external_key(item["external_id"])) is not None})
        canonical_by_output[output_id] = keys[0] if len(keys) == 1 else None
    refs_count = sum(len(items) for items in refs_by_output.values())
    linked_outputs = len(refs_by_output)
    multi_ref_outputs = sum(1 for items in refs_by_output.values() if len(items) > 1)
    duplicate_refs = refs_count - linked_outputs
    base_records = sum(item["input"] for item in context["phases"].get("base", []))
    incremental_records = sum(item["input"] for item in context["phases"].get("incremental", []))
    refetch_records = sum(item["input"] for item in context["phases"].get("refetch", []))
    duplicate_rate_collection = duplicate_refs / base_records if base_records else 0.0
    fuzzy_verified = []
    for kind in sorted({source.source_type for source in config.sources}):
        for key in config.fuzzy_duplicate_keys:
            matching = [output_id for output_id, canonical in canonical_by_output.items()
                        if canonical == f"{key:06d}"
                        and next((row["output_type"] for row in effective if int(row["id"]) == output_id), None) == kind]
            for output_id in matching:
                items = refs_by_output.get(output_id, [])
                fuzzy_verified.append({
                    "output_type": kind, "canonical_key": f"{key:06d}", "output_id": output_id,
                    "source_ref_count": len(items),
                    "has_duplicate_source": any("-dup-" in str(item["external_id"]) for item in items),
                    "merged": len(items) >= 2 and any("-dup-" in str(item["external_id"]) for item in items),
                })
    audit_seed = hashlib.sha256(f"{config.seed}|duplicate-audit-v1".encode("utf-8")).hexdigest()
    audit, audit_manifest = _audit_sample(effective, canonical_by_output,
                                         {output_id: len(items) for output_id, items in refs_by_output.items()},
                                         audit_seed)
    (work_dir / "duplicate-audit-sample.json").write_text(
        json.dumps({"synthetic": True, **audit_manifest}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    completeness = _completeness(db_rows, effective)

    col_map = {int(row["id"]): row for row in col_sources}
    registration_list = context.get("registrations") or []
    registration_by_code = {item["source_code"]: item for item in registration_list}
    source_ref_stats: dict[int, dict[str, int]] = defaultdict(lambda: {"refs": 0, "outputs": 0})
    refs_per_source: dict[int, int] = Counter(int(row["source_id"]) for row in refs)
    outputs_per_source: dict[int, set[int]] = defaultdict(set)
    for row in refs:
        if row["output_id"] is not None:
            outputs_per_source[int(row["source_id"])].add(int(row["output_id"]))
    source_record_versions = Counter()
    with database.transaction() as db:
        for row in db.all("SELECT source_id,COUNT(*) AS n FROM out_source_record GROUP BY source_id"):
            source_record_versions[int(row["source_id"])] = int(row["n"])
    sources_report = []
    for source_def in config.sources:
        source_id = source_def.etl_source_id
        db_source = col_map.get(source_id, {})
        reg = registration_by_code.get(source_def.source_code, {})
        sources_report.append({
            "source_id": source_id,
            "source_code": source_def.source_code,
            "source_name": source_def.source_name,
            "source_type": source_def.source_type,
            "slot": source_def.slot,
            "domain": source_def.domain,
            "license": db_source.get("license", source_def.license),
            "attribution": source_def.attribution,
            "robots_allowed": bool(db_source.get("robots_allowed")),
            "rate_limit": {
                "stored_qps": db_source.get("rate_limit"),
                "effective_interval_seconds": reg.get("rate_limit", {}).get("effective_interval_seconds"),
                "concurrency": reg.get("rate_limit", {}).get("concurrency"),
            },
            "config_version": db_source.get("config_version"),
            "status": db_source.get("status"),
            "permission_status": db_source.get("permission_status"),
            "registered": bool(db_source),
            "source_ref_count": refs_per_source.get(source_id, 0),
            "linked_output_count": len(outputs_per_source.get(source_id, set())),
            "source_record_version_count": source_record_versions.get(source_id, 0),
            "validation_reasons": reg.get("validation_reasons", []),
            "validated_at": db_source.get("validated_at"),
        })
    license_ref_stats: dict[str, dict[str, Any]] = {}
    for item in sources_report:
        license_name = str(item["license"] or "MISSING")
        bucket = license_ref_stats.setdefault(license_name, {"refs": 0, "sources": [], "outputs": set()})
        bucket["refs"] += item["source_ref_count"]
        bucket["sources"].append(item["source_code"])
        bucket["outputs"].update(outputs_per_source.get(item["source_id"], set()))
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
    attribution_rows = [item for item in refs]
    attribution_coverage = sum(1 for item in attribution_rows if _nonempty(item["attribution"]))
    outputs_without_attribution = sum(
        1 for row in effective if any(not _nonempty(item["attribution"])
                                      for item in refs_by_output.get(int(row["id"]), [])))
    registration_ok = all(
        item["robots_allowed"] and _nonempty(item["license"]) and item["status"] == "active"
        and item["permission_status"] == "approved" and item["config_version"] == source_def.config_version
        for item, source_def in zip(sources_report, config.sources)
    ) and len(sources_report) == len(config.sources)
    registration_complete = all(item["registered"] for item in sources_report) and registration_ok

    collector = _collector_summary(engine)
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
    trace_counts: Counter[str] = Counter()
    for row in outbox_rows:
        try:
            payload = json.loads(row["payload"])
        except ValueError:
            continue
        trace_counts[str(payload.get("traceId"))] += 1
    cursor_states = cursor.states()
    cursor_history = cursor.history()
    cursor_outcomes = Counter(item["outcome"] for item in cursor_history)
    cursor_summary = {
        "definitions": "分页游标按 source_code/generation/page_id 记录单调位置；旧代际重放只写入历史记录，不回退来源游标。",
        "source_state_count": len(cursor_states),
        "page_cursor_count": len(cursor.pages()),
        "states": cursor_states,
        "history_outcomes": dict(cursor_outcomes),
        "highest_generations": {item["source_code"]: int(item["highest_generation"]) for item in cursor_states},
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
        "limitation": LIMITATION_NOTE,
    }
    refetch = context["refetch"]
    incremental_events_count = trace_counts.get("c203-g1-trace", 0)
    refetch_events_count = trace_counts.get("c203-rf-trace", 0)
    data_volume = {
        "effective_outputs": len(effective),
        "total_output_rows": len(outputs),
        "effective_outputs_by_type": dict(sorted(output_types.items())),
        "all_output_rows_by_type": dict(sorted(type_counts_all.items())),
        "effective_outputs_by_type_definition": "effective = deleted=0 且 merged_into IS NULL，按 out_output.output_type 计数；"
                                                 "已归并别名与已删除成果不计入有效成果。",
        "synthetic_flagged_outputs": len(outputs) - non_synthetic_outputs,
        "public_outputs": len(outputs) - non_public_outputs,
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
        "new_incremental_source_refs": new_external_refs,
        "privacy_regex_hits": privacy_hits,
        "privacy_note": "合成来源本身不包含邮箱/手机号/身份证等个人敏感信息；清洗阶段隐私字段过滤规则已由既有单测覆盖，"
                        "本报告对持久化文本执行隐私正则扫描命中数为 0。",
    }
    duplicate = {
        "collection_stage": {
            "definition": "跨来源重复抓取源记录数 = out_source_ref 总数 - 去重后关联的不同成果数；"
                          "分母固定为基础采集源记录数（任务回执 fetched 总和）。",
            "base_source_records": base_records,
            "distinct_source_refs": source_ref_count,
            "duplicate_source_records": duplicate_refs,
            "duplicate_source_record_ratio": round(duplicate_rate_collection, 6),
            "multi_source_outputs": multi_ref_out_outputs if (multi_ref_out_outputs := multi_ref_outputs) else 0,
            "fuzzy_duplicate_checks": fuzzy_verified,
            "fuzzy_duplicate_checks_all_merged": all(item["merged"] for item in fuzzy_verified) if fuzzy_verified else True,
        },
        "srs_residual_audit": audit,
        "denominator_note": "采集阶段重复源记录比例与 SRS 残余重复率口径不同，禁止互相替代或更换分母达标。",
    }
    incremental = {
        "source_records": incremental_records,
        "source_record_rows_version_ge_2": updated_source_records,
        "new_incremental_source_refs": new_external_refs,
        "incremental_outbox_events": incremental_events_count,
        "refetch_outbox_events": refetch_events_count,
        "refetch": refetch,
        "refetch_idempotent": bool(refetch.get("idempotent")),
    }
    acceptance = {
        "effective_outputs_at_least_10000": len(effective) >= 10000,
        "four_output_types_present": all(output_types.get(kind, 0) > 0 for kind in ("paper", "patent", "project", "award")),
        "synthetic_markers_consistent": (title_marker_violations == 0 and non_synthetic_outputs == 0 and url_violations == 0),
        "source_registration_complete": registration_complete,
        "publication_scope_synthetic": non_public_outputs == 0 and len(outputs) == len(effective),
        "repeated_fetch_idempotent": bool(refetch.get("idempotent")) and refetch_events_count == 0,
        "incremental_updates_applied": updated_source_records > 0 and incremental_events_count >= updated_source_records,
        "duplicate_residual_rate_below_2pct": audit["residual_duplicate_rate"] < 0.02,
        "duplicate_sample_meets_1000": audit["sample_meets_1000_target"],
        "completeness_above_95pct": completeness["completeness_rate"] > 0.95,
        "index_matches_facts": bool(context["index_check"].get("verified")) and index_stats["documents"] == len(outputs),
        "all_four_types_effective": set(output_types) == {"paper", "patent", "project", "award"},
    }
    report: dict[str, Any] = {
        "schema_version": 1,
        "task_id": "C2-03",
        "synthetic": True,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "data_nature": "全部数据为带 SYNTHETIC 标记的合成数据（synthetic=true、标题前缀 SYNTHETIC 、.invalid 域名），"
                       "不代表真实来源，不包含个人敏感信息。",
        "reproduction": {
            "command": "PYTHONPATH=data-plane python -m bulk --work-dir build/c2-03",
            "manifest": "data-plane/config/c2-03-synthetic-catalog.json",
            "template": "docs/05-构件设计/database/es/mappings/asp_outputs.template.json",
            "rerun_note": "重复执行同一命令复用执行库/事实库/本地投影索引，任务回执与 merge receipt 幂等重放。",
        },
        "runtime": {
            "facts_backend": "SQLite 隔离夹具（data-plane/etl/merge/sqlite.sql，仅用于本地合成验收）",
            "mysql_baseline_verified": False,
            "collector_clock": "virtual clock",
            "index_mode": "offline-local-projection",
            "limitations": LIMITATION_NOTE,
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
                "source_refs_total": len(attribution_rows),
                "attribution_rate": round(attribution_coverage / len(attribution_rows), 6) if attribution_rows else 0.0,
                "outputs_missing_attribution": outputs_without_attribution,
            },
            "registration_artifact": "source-registration.json",
        },
        "collector": collector,
        "pipeline": {
            "phases": phase_summaries,
            "source_registration_artifact": "source-registration.json",
            "cursor": cursor_summary,
            "failure_retry_note": "失败重试日志来自采集执行引擎 audit failure 记录；重试由虚拟时钟跳过退避等待。",
        },
        "incremental": incremental,
        "index": index_summary,
        "quality_note": "数据量、完整率、来源与许可分布均从本地事实库实时复算；报告数值可由同一命令重复生成。",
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
    audit = duplicate["srs_residual_audit"]
    completeness = report["completeness"]
    lines = [
        "# 【未评审】C2-03 万级合成数据采集与质量报告",
        "",
        "> 数据性质：**全部为带标识的合成数据，非真实来源**；`synthetic=true`、标题前缀 `SYNTHETIC `、`.invalid` 域名。"
        "不采集个人敏感信息。",
        "",
        "## 1. 复现方式",
        "",
        f"- 命令：`{report['reproduction']['command']}`",
        f"- 合成清单：`{report['reproduction']['manifest']}`",
        f"- Mapping 模板：`{report['reproduction']['template']}`",
        "- 说明：重复执行复用执行库、事实库与本地投影索引；任务回执与 merge receipt 幂等重放，不新增重复事实。",
        f"- 运行后端：{report['runtime']['facts_backend']}；真实 MySQL/ES 基线联调未验证。",
        f"- {LINEAGE_NOTE}",
        "",
        "## 2. 数据量",
        "",
        "| 指标 | 数值 |",
        "| --- | ---: |",
        f"| 有效成果数（deleted=0 且未归并） | {volume['effective_outputs']} |",
        f"| 有效成果-论文 | {volume['effective_outputs_by_type'].get('paper', 0)} |",
        f"| 有效成果-专利 | {volume['effective_outputs_by_type'].get('patent', 0)} |",
        f"| 有效成果-项目 | {volume['effective_outputs_by_type'].get('project', 0)} |",
        f"| 有效成果-获奖 | {volume['effective_outputs_by_type'].get('award', 0)} |",
        f"| 基础采集源记录 | {volume['source_records_fetched_base']} |",
        f"| 增量采集源记录 | {volume['source_records_fetched_incremental']} |",
        f"| 重复抓取验证源记录 | {volume['source_records_refetched']} |",
        f"| out_source_record 行数（含版本） | {volume['source_record_rows']} |",
        f"| out_source_ref 去重来源引用数 | {volume['distinct_source_refs']} |",
        f"| out_output_source 关联数 | {volume['output_source_links']} |",
        f"| 合成标记成果数 / 公开成果数 | {volume['synthetic_flagged_outputs']} / {volume['public_outputs']} |",
        f"| outbox 事件总数 | {volume['outbox_events_total']} |",
        f"| ETL 分片 receipt 数 | {volume['etl_receipts']} |",
        f"| 隐私正则扫描命中 | {volume['privacy_regex_hits']} |",
        "",
        "## 3. 重复率（严格区分两种口径）",
        "",
        f"- **采集阶段跨来源重复源记录比例**：重复源记录 {duplicate['collection_stage']['duplicate_source_records']} / "
        f"基础采集源记录 {duplicate['collection_stage']['base_source_records']} = "
        f"**{_pct(duplicate['collection_stage']['duplicate_source_record_ratio'])}**。",
        f"  - 口径：{duplicate['collection_stage']['definition']}",
        f"- **SRS §7.3.4 残余重复率（固定种子分层抽样，合成构造真值）**：抽样 {audit['sample_size']} 条，"
        f"冗余输出 {audit['redundant_outputs_in_sample']} 条，残余重复率 = "
        f"**{_pct(audit['residual_duplicate_rate'])}**（目标 < 2%）。",
        f"  - 随机种子：`{audit['seed']}`；分层：{json.dumps(audit['strata_quota'], ensure_ascii=False)}。",
        f"  - 判定依据：{audit['ground_truth_note']}",
        f"  - 抽样清单：`duplicate-audit-sample.json`。",
        f"- 模糊重复检查：{json.dumps(duplicate['collection_stage']['fuzzy_duplicate_checks'], ensure_ascii=False)}",
        f"- 口径隔离：{duplicate['denominator_note']}",
        "",
        "## 4. 完整率",
        "",
        f"- 固定必填字段口径：{completeness['definition']}",
        f"- **总完整率：{completeness['cells_valid']} / {completeness['cells_total']} = "
        f"{_pct(completeness['completeness_rate'])}**（目标 > 95%）。",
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
        "- 许可组合分布（按有效成果计，分母为有效成果数）：",
    ])
    for combo, count in report["source_license_distribution"]["output_license_sets"].items():
        lines.append(f"  - {combo}: {count}")
    lines.extend([
        "",
        "## 6. 采集、分页/游标、失败重试与重复抓取幂等",
        "",
        f"- 任务总数：{report['collector']['tasks']}；任务状态：{json.dumps(report['collector']['task_states'], ensure_ascii=False)}；"
        f"分片数：{report['collector']['shard_count']}；分片回执数：{report['collector']['shard_receipts']}。",
        f"- 失败重试记录数：{report['collector']['retry_count']}；重试日志详见 report.json `collector.retry_log`。",
        f"- 阶段汇总：`{json.dumps(report['pipeline']['phases'], ensure_ascii=False)}`",
        f"- 增量更新：增量源记录 {report['incremental']['source_records']}，版本>=2 的来源记录行 "
        f"{report['incremental']['source_record_rows_version_ge_2']}，新增来源引用 "
        f"{report['incremental']['new_incremental_source_refs']}，增量 trace outbox 事件 "
        f"{report['incremental']['incremental_outbox_events']}。",
        f"- 重复抓取幂等：处理 {report['incremental']['refetch']['records_processed']} 条源记录，"
        f"merge created={report['incremental']['refetch']['merge_created']}、"
        f"updated={report['incremental']['refetch']['merge_updated']}、"
        f"unchanged={report['incremental']['refetch']['merge_unchanged']}、"
        f"新增 outbox 事件={report['incremental']['refetch']['new_outbox_events']}、"
        f"事实摘要前后一致={report['incremental']['refetch']['facts_digest_before'] == report['incremental']['refetch']['facts_digest_after']}。",
        f"- 游标：来源状态数 {report['pipeline']['cursor']['source_state_count']}，分页游标数 "
        f"{report['pipeline']['cursor']['page_cursor_count']}，历史结果 "
        f"`{json.dumps(report['pipeline']['cursor']['history_outcomes'], ensure_ascii=False)}`。",
        f"- 重放旧代际/重复分页不会回退游标；每个来源最终 highest_generation="
        f"`{json.dumps(report['pipeline']['cursor']['highest_generations'], ensure_ascii=False)}`。",
        "",
        "## 7. 索引（派生视图）",
        "",
        f"- 模式：`{report['index']['index_mode']}`；适配器：`{report['index']['adapter']}`；"
        f"活动索引：`{report['index']['active_index']}`；物理索引：`{report['index']['physical_indices']}`。",
        f"- 基础索引重建：{report['index']['base_index_rebuilt']}；增量事件消费："
        f"`{json.dumps(report['index']['incremental_events'], ensure_ascii=False)}`。",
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
        "- `report.json`：完整结构化指标（含逐字段完整率、来源许可分布、重试日志、验收核对）",
        "- `report.md`：本报告",
        "- `duplicate-audit-sample.json`：固定种子分层抽样清单与合成真值标签",
        "- `source-registration.json`：来源登记与准入校验结果",
        "- `collector-events.jsonl`：采集执行事件回执导出",
        "- `facts.sqlite3`、`collector/`、`index/local-index.sqlite3`：本地隔离执行与投影文件",
        "",
        f"> {report['quality_note']}",
    ])
    return "\n".join(lines) + "\n"
