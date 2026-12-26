"""F2-03 ETL 5,000 条单批吞吐基准脚本。

复用仓库既有合成目录生成器（c2-03-synthetic-catalog.json），将 11,000 条四类合成记录
按固定批大小（默认 5,000 条/批）切分为完整批次与余量批，逐批经既有 clean_batch 与唯一
事实写入口 Merger.apply 真实写入隔离 MySQL 8.0 数据库，使用 time.perf_counter() 分别
计时清洗与合并写库阶段，并与 120 秒单批阈值对账。
"""

from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import platform
import secrets
import subprocess
import sys
import time
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[1]
DATA_PLANE_DIR = REPO_ROOT / "data-plane"
if str(DATA_PLANE_DIR) not in sys.path:
    sys.path.insert(0, str(DATA_PLANE_DIR))

from collector.sources.catalog import CatalogConfig, CatalogSource, load_catalog_config
from etl.clean import clean_batch
from etl.merge import Merger, identifier
from etl.merge.database import Database
from etl.merge.registration import register_sources
from etl.models import CleanedRecord, Receipt, SourceSpec

DEFAULT_MANIFEST = Path("data-plane/config/c2-03-synthetic-catalog.json")
DEFAULT_BASELINE = Path("infra/db/migration/V1__baseline.sql")
DEFAULT_OUTPUT = Path("build/f2-03/benchmark-result.json")


def _git_commit() -> str:
    """读取当前仓库提交号；无 git 命令时回退读取 .git/HEAD。"""
    try:
        out = subprocess.check_output(
            ["git", "rev-parse", "--short=8", "HEAD"],
            cwd=REPO_ROOT,
            text=True,
            stderr=subprocess.DEVNULL,
        )
        if out.strip():
            return out.strip()
    except (OSError, subprocess.SubprocessError):
        pass
    head_file = REPO_ROOT / ".git" / "HEAD"
    if not head_file.is_file():
        return "unknown"
    head = head_file.read_text(encoding="utf-8").strip()
    if head.startswith("ref: "):
        ref_path = REPO_ROOT / ".git" / head[5:].strip()
        if ref_path.is_file():
            return ref_path.read_text(encoding="utf-8").strip()[:8]
        packed = REPO_ROOT / ".git" / "packed-refs"
        if packed.is_file():
            target = head[5:].strip()
            for line in packed.read_text(encoding="utf-8").splitlines():
                if not line.startswith("#") and " " in line:
                    sha, ref = line.split(" ", 1)
                    if ref.strip() == target:
                        return sha[:8]
        return "unknown"
    return head[:8] or "unknown"


def _load_interleaved_records(
    config: CatalogConfig,
) -> tuple[list[tuple[str, dict[str, Any]]], dict[str, SourceSpec]]:
    """按 12 个来源轮转分页加载基础代际合成记录，保证每批覆盖四类成果与跨来源重复。"""
    catalogs = {src.source_code: CatalogSource(config, src) for src in config.sources}
    source_specs = {
        src.source_code: SourceSpec.model_validate(
            src.to_etl_source(config.taxonomy_version, config.field_codes)
        )
        for src in config.sources
    }
    page_lists = {
        src.source_code: catalogs[src.source_code].page_ids(config.base_generation)
        for src in config.sources
    }
    max_pages = max((len(pages) for pages in page_lists.values()), default=0)

    items: list[tuple[str, dict[str, Any]]] = []
    for page_idx in range(max_pages):
        for src in config.sources:
            pages = page_lists[src.source_code]
            if page_idx >= len(pages):
                continue
            page = catalogs[src.source_code].page(pages[page_idx])
            for record in page.records:
                items.append((src.source_code, record.model_dump(mode="json")))
    return items, source_specs


def _split_batches(
    items: list[tuple[str, dict[str, Any]]],
    batch_size: int,
) -> list[list[tuple[str, dict[str, Any]]]]:
    if batch_size <= 0:
        raise ValueError("batch_size 必须为正整数")
    return [items[i : i + batch_size] for i in range(0, len(items), batch_size)]


def _load_baseline_sql(baseline_path: Path) -> list[str]:
    text = baseline_path.read_text(encoding="utf-8-sig")
    body = "\n".join(
        line for line in text.splitlines() if not line.lstrip().startswith("--")
    )
    return [stmt.strip() for stmt in body.split(";") if stmt.strip()]


def _create_isolated_mysql_db(
    host: str,
    port: int,
    user: str,
    password: str,
    db_name: str,
    baseline_path: Path,
) -> dict[str, Any]:
    """在目标 MySQL 实例创建隔离库并导入 36 表基线，返回服务端元信息。"""
    import pymysql

    conn = pymysql.connect(
        host=host,
        port=port,
        user=user,
        password=password,
        charset="utf8mb4",
        autocommit=True,
    )
    try:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT VERSION(), @@innodb_buffer_pool_size, @@max_allowed_packet"
            )
            version, buffer_pool, max_packet = cur.fetchone()
            cur.execute(
                f"CREATE DATABASE `{db_name}` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
            )
            cur.execute(f"USE `{db_name}`")
            for stmt in _load_baseline_sql(baseline_path):
                cur.execute(stmt)
            cur.execute("SHOW TABLES")
            table_count = len(cur.fetchall())
        return {
            "mysql_version": str(version),
            "innodb_buffer_pool_bytes": int(buffer_pool),
            "max_allowed_packet_bytes": int(max_packet),
            "baseline_tables": table_count,
        }
    finally:
        conn.close()


def _drop_mysql_db(
    host: str, port: int, user: str, password: str, db_name: str
) -> None:
    import pymysql

    conn = pymysql.connect(
        host=host,
        port=port,
        user=user,
        password=password,
        charset="utf8mb4",
        autocommit=True,
    )
    try:
        with conn.cursor() as cur:
            cur.execute(f"DROP DATABASE IF EXISTS `{db_name}`")
    finally:
        conn.close()


def _query_mysql_meta(database: Database) -> dict[str, Any]:
    with database.transaction() as db:
        row = db.one(
            "SELECT VERSION() AS v, @@innodb_buffer_pool_size AS bp, @@max_allowed_packet AS mp"
        )
        tables = db.all("SHOW TABLES")
    return {
        "mysql_version": str(row["v"]) if row else "unknown",
        "innodb_buffer_pool_bytes": int(row["bp"]) if row else 0,
        "max_allowed_packet_bytes": int(row["mp"]) if row else 0,
        "baseline_tables": len(tables),
    }


def _count_table(database: Database, table: str) -> int:
    with database.transaction() as db:
        row = db.one(f"SELECT COUNT(*) AS n FROM `{table}`")
        return int(row["n"]) if row else 0


def _collect_db_counts(database: Database) -> dict[str, int]:
    tables = [
        "out_output",
        "out_paper",
        "out_patent",
        "out_project",
        "out_award",
        "out_source_record",
        "out_source_ref",
        "out_output_source",
        "out_output_author",
        "sch_scholar",
        "evt_outbox",
        "gov_governance_item",
        "evt_consumed",
        "sys_audit_log",
    ]
    counts: dict[str, int] = {}
    with database.transaction() as db:
        for table in tables:
            row = db.one(f"SELECT COUNT(*) AS n FROM `{table}`")
            counts[table] = int(row["n"]) if row else 0
    return counts


def _clean_batch_grouped(
    batch_items: list[tuple[str, dict[str, Any]]],
    source_specs: dict[str, SourceSpec],
) -> tuple[list[CleanedRecord], int, int]:
    """按来源分组调用既有 clean_batch，返回清洗后记录、拒绝数与告警数。"""
    grouped: dict[str, list[dict[str, Any]]] = defaultdict(list)
    for source_code, raw in batch_items:
        grouped[source_code].append(raw)

    cleaned_records: list[CleanedRecord] = []
    rejected_count = 0
    warning_count = 0
    for source_code, raw_records in grouped.items():
        clean_result = clean_batch(
            raw_records, source_specs[source_code], formal=False
        )
        cleaned_records.extend(clean_result.records)
        rejected_count += clean_result.skipped
        warning_count += clean_result.warning_count
    return cleaned_records, rejected_count, warning_count


def run_benchmark(
    *,
    manifest_path: Path,
    baseline_path: Path,
    batch_size: int,
    threshold_seconds: float,
    host: str,
    port: int,
    user: str,
    password: str,
    database_name: str | None,
    create_isolated_db: bool,
    keep_db: bool,
    allow_small: bool,
) -> dict[str, Any]:
    """执行逐批真实 ETL 清洗与 MySQL 合并写入基准，返回结构化实测报告。"""
    config = load_catalog_config(manifest_path)
    t_gen_start = time.perf_counter()
    all_items, source_specs = _load_interleaved_records(config)
    data_gen_seconds = time.perf_counter() - t_gen_start

    batches = _split_batches(all_items, batch_size)
    full_batch_count = sum(1 for b in batches if len(b) == batch_size)
    if not allow_small:
        if len(all_items) < 10000:
            raise ValueError(f"有效输入记录不足 10,000 条：实际 {len(all_items)}")
        if full_batch_count < 2:
            raise ValueError(f"完整批次不足 2 批：实际 {full_batch_count}")

    run_id = datetime.now(timezone.utc).strftime("%Y%m%d%H%M%S") + "_" + secrets.token_hex(3)
    target_db = database_name or f"asp_etl_bench_{run_id}"
    if target_db == "asp":
        raise ValueError("禁止在主业务库 asp 上运行基准测试，请使用隔离数据库")

    created_db = False
    t_setup_start = time.perf_counter()
    if create_isolated_db:
        mysql_meta = _create_isolated_mysql_db(
            host, port, user, password, target_db, baseline_path
        )
        created_db = True
    else:
        mysql_meta = {}

    prev_env = {
        key: os.environ.get(key)
        for key in (
            "ASP_ETL_MYSQL_HOST",
            "ASP_ETL_MYSQL_PORT",
            "ASP_ETL_MYSQL_USER",
            "ASP_ETL_MYSQL_PASSWORD",
            "ASP_ETL_MYSQL_DATABASE",
        )
    }
    os.environ["ASP_ETL_MYSQL_HOST"] = host
    os.environ["ASP_ETL_MYSQL_PORT"] = str(port)
    os.environ["ASP_ETL_MYSQL_USER"] = user
    os.environ["ASP_ETL_MYSQL_PASSWORD"] = password
    os.environ["ASP_ETL_MYSQL_DATABASE"] = target_db

    try:
        database = Database.from_env()
        if not mysql_meta:
            mysql_meta = _query_mysql_meta(database)

        register_sources(database, [src.to_registration() for src in config.sources])
        with database.transaction() as db:
            for code in config.field_codes:
                if (
                    db.one(
                        "SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?",
                        (code, config.taxonomy_version),
                    )
                    is None
                ):
                    db.execute(
                        "INSERT INTO sch_field (id,code,name,taxonomy_version,depth) VALUES (?,?,?,?,?)",
                        (
                            identifier("field", config.taxonomy_version, code),
                            code,
                            f"合成领域 {code}",
                            config.taxonomy_version,
                            1,
                        ),
                    )
        setup_seconds = time.perf_counter() - t_setup_start

        merger = Merger(database, formal=False, publish_synthetic=True)
        batch_reports: list[dict[str, Any]] = []
        started_at_utc = datetime.now(timezone.utc).isoformat()

        for index, batch_items in enumerate(batches, start=1):
            type_dist = Counter(raw.get("type", "unknown") for _, raw in batch_items)
            outbox_before = _count_table(database, "evt_outbox")

            t_clean_start = time.perf_counter()
            cleaned_records, rejected_count, warning_count = _clean_batch_grouped(
                batch_items, source_specs
            )
            clean_seconds = time.perf_counter() - t_clean_start

            receipt = Receipt(
                event_id=f"evt_{run_id}_b{index:02d}",
                task_id=f"f203_{run_id}",
                shard_id=f"batch_{index:02d}",
                trace_id=f"trc_{run_id}",
            )

            t_merge_start = time.perf_counter()
            merge_result = merger.apply(cleaned_records, receipt)
            merge_seconds = time.perf_counter() - t_merge_start

            total_seconds = clean_seconds + merge_seconds
            outbox_after = _count_table(database, "evt_outbox")
            outbox_delta = outbox_after - outbox_before

            input_count = len(batch_items)
            cleaned_count = len(cleaned_records)
            succeeded_count = (
                merge_result.created + merge_result.updated + merge_result.unchanged
            )
            reconciled = (
                cleaned_count + rejected_count == input_count
                and succeeded_count + merge_result.governance == cleaned_count
                and outbox_delta == merge_result.created + merge_result.updated
            )
            is_full_batch = input_count == batch_size
            within_threshold = total_seconds <= threshold_seconds

            batch_reports.append(
                {
                    "batch_no": index,
                    "batch_kind": "full" if is_full_batch else "remainder",
                    "task_id": receipt.task_id,
                    "shard_id": receipt.shard_id,
                    "event_id": receipt.event_id,
                    "input_count": input_count,
                    "type_distribution": dict(sorted(type_dist.items())),
                    "cleaned_count": cleaned_count,
                    "rejected_count": rejected_count,
                    "warning_count": warning_count,
                    "succeeded_count": succeeded_count,
                    "created": merge_result.created,
                    "updated": merge_result.updated,
                    "unchanged": merge_result.unchanged,
                    "governance": merge_result.governance,
                    "notices": merge_result.notices,
                    "replayed": merge_result.replayed,
                    "outbox_delta": outbox_delta,
                    "clean_seconds": round(clean_seconds, 4),
                    "merge_seconds": round(merge_seconds, 4),
                    "total_seconds": round(total_seconds, 4),
                    "throughput_records_per_sec": round(
                        input_count / total_seconds, 2
                    )
                    if total_seconds > 0
                    else 0.0,
                    "threshold_seconds": threshold_seconds,
                    "within_threshold": within_threshold,
                    "reconciled": reconciled,
                }
            )

        finished_at_utc = datetime.now(timezone.utc).isoformat()
        db_counts = _collect_db_counts(database)

        full_batches = [b for b in batch_reports if b["batch_kind"] == "full"]
        all_full_passed = all(b["within_threshold"] for b in full_batches)
        all_reconciled = all(b["reconciled"] for b in batch_reports)

        return {
            "task": "F2-03",
            "run_id": run_id,
            "started_at_utc": started_at_utc,
            "finished_at_utc": finished_at_utc,
            "git_commit": _git_commit(),
            "manifest": manifest_path.relative_to(REPO_ROOT).as_posix()
            if manifest_path.is_relative_to(REPO_ROOT)
            else manifest_path.as_posix(),
            "baseline": baseline_path.relative_to(REPO_ROOT).as_posix()
            if baseline_path.is_relative_to(REPO_ROOT)
            else baseline_path.as_posix(),
            "environment": {
                "platform": platform.platform(),
                "python_version": platform.python_version(),
                "cpu_count": os.cpu_count(),
                "mysql_host": host,
                "mysql_port": port,
                "mysql_database": target_db,
                "isolated_db_created": created_db,
                "isolated_db_dropped": created_db and not keep_db,
                **mysql_meta,
            },
            "parameters": {
                "total_input_records": len(all_items),
                "batch_size": batch_size,
                "total_batches": len(batches),
                "full_batches": len(full_batches),
                "threshold_seconds": threshold_seconds,
                "data_generation_seconds": round(data_gen_seconds, 4),
                "db_setup_seconds": round(setup_seconds, 4),
            },
            "batches": batch_reports,
            "summary": {
                "total_clean_seconds": round(
                    sum(b["clean_seconds"] for b in batch_reports), 4
                ),
                "total_merge_seconds": round(
                    sum(b["merge_seconds"] for b in batch_reports), 4
                ),
                "total_etl_seconds": round(
                    sum(b["total_seconds"] for b in batch_reports), 4
                ),
                "max_full_batch_seconds": max(
                    (b["total_seconds"] for b in full_batches), default=0.0
                ),
                "min_full_batch_seconds": min(
                    (b["total_seconds"] for b in full_batches), default=0.0
                ),
                "all_full_batches_within_threshold": all_full_passed,
                "all_batches_reconciled": all_reconciled,
                "passed": all_full_passed and all_reconciled,
            },
            "db_counts": db_counts,
        }
    finally:
        for key, value in prev_env.items():
            if value is None:
                os.environ.pop(key, None)
            else:
                os.environ[key] = value
        if created_db and not keep_db:
            _drop_mysql_db(host, port, user, password, target_db)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="F2-03 ETL 5,000 条单批吞吐基准（真实 MySQL 事务写入）"
    )
    parser.add_argument(
        "--manifest",
        type=Path,
        default=REPO_ROOT / DEFAULT_MANIFEST,
        help="合成来源清单路径（默认 data-plane/config/c2-03-synthetic-catalog.json）",
    )
    parser.add_argument(
        "--baseline",
        type=Path,
        default=REPO_ROOT / DEFAULT_BASELINE,
        help="MySQL 基线 DDL 路径（默认 infra/db/migration/V1__baseline.sql）",
    )
    parser.add_argument("--batch-size", type=int, default=5000, help="单批记录数（默认 5000）")
    parser.add_argument(
        "--threshold-seconds",
        type=float,
        default=120.0,
        help="单批耗时阈值秒数（默认 120.0）",
    )
    parser.add_argument(
        "--host",
        default=os.environ.get("ASP_ETL_MYSQL_HOST", "127.0.0.1"),
        help="MySQL 主机（默认 ASP_ETL_MYSQL_HOST 或 127.0.0.1）",
    )
    parser.add_argument(
        "--port",
        type=int,
        default=int(os.environ.get("ASP_ETL_MYSQL_PORT", "3307")),
        help="MySQL 端口（默认 ASP_ETL_MYSQL_PORT 或 3307）",
    )
    parser.add_argument(
        "--user",
        default=os.environ.get("ASP_ETL_MYSQL_USER", "root"),
        help="MySQL 用户名（默认 ASP_ETL_MYSQL_USER 或 root）",
    )
    parser.add_argument(
        "--password",
        default=os.environ.get("ASP_ETL_MYSQL_PASSWORD", ""),
        help="MySQL 密码（默认读取 ASP_ETL_MYSQL_PASSWORD）",
    )
    parser.add_argument(
        "--database",
        default=None,
        help="指定隔离数据库名；省略时自动生成 asp_etl_bench_<run_id>",
    )
    parser.add_argument(
        "--use-existing-db",
        action="store_true",
        help="复用已初始化基线的隔离数据库，不自动 CREATE/DROP DATABASE",
    )
    parser.add_argument(
        "--keep-db",
        action="store_true",
        help="测试结束后保留临时隔离数据库便于排查",
    )
    parser.add_argument(
        "--allow-small",
        action="store_true",
        help="允许不足 10,000 条或不足 2 个完整批（仅用于小样本调试）",
    )
    parser.add_argument(
        "--output-json",
        type=Path,
        default=REPO_ROOT / DEFAULT_OUTPUT,
        help="结构化结果输出路径（默认 build/f2-03/benchmark-result.json）",
    )
    args = parser.parse_args(argv)

    result = run_benchmark(
        manifest_path=args.manifest.resolve(),
        baseline_path=args.baseline.resolve(),
        batch_size=args.batch_size,
        threshold_seconds=args.threshold_seconds,
        host=args.host,
        port=args.port,
        user=args.user,
        password=args.password,
        database_name=args.database,
        create_isolated_db=not args.use_existing_db,
        keep_db=args.keep_db,
        allow_small=args.allow_small,
    )

    if args.output_json:
        args.output_json.parent.mkdir(parents=True, exist_ok=True)
        args.output_json.write_text(
            json.dumps(result, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0 if result["summary"]["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
