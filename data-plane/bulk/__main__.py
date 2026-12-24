"""C2-03 命令行入口：运行合成或真实公开源全链路并输出质量报告摘要。"""
import argparse
import json
import sys
from pathlib import Path

from bulk.pipeline import run_pipeline
from bulk.real_pipeline import run_real_pipeline


def _default_work_dir(mode: str) -> str:
    return "build/c2-03-real" if mode == "openalex" else "build/c2-03"


def _synthetic_summary(report: dict, work_dir: Path) -> dict:
    volume = report["data_volume"]
    duplicate = report["duplicate_rate"]
    completeness = report["completeness"]
    acceptance = report["acceptance"]
    return {
        "synthetic": report["synthetic"],
        "effective_outputs": volume["effective_outputs"],
        "by_type": volume["effective_outputs_by_type"],
        "source_records_base": volume["source_records_fetched_base"],
        "source_records_incremental": volume["source_records_fetched_incremental"],
        "source_records_refetched": volume["source_records_refetched"],
        "duplicate_source_record_ratio": duplicate["collection_stage"]["duplicate_source_record_ratio"],
        "residual_duplicate_rate": duplicate["srs_residual_audit"]["residual_duplicate_rate"],
        "duplicate_sample_size": duplicate["srs_residual_audit"]["sample_size"],
        "completeness_rate": completeness["completeness_rate"],
        "cells_valid": completeness["cells_valid"],
        "cells_total": completeness["cells_total"],
        "retry_count": report["collector"]["retry_count"],
        "refetch_idempotent": report["incremental"]["refetch_idempotent"],
        "index_mode": report["index"]["index_mode"],
        "index_documents": report["index"]["stats"]["documents"],
        "acceptance_all_passed": all(acceptance.values()),
        "failed_acceptance": [key for key, value in acceptance.items() if not value],
        "report": (work_dir / "report.md").as_posix(),
        "report_json": (work_dir / "report.json").as_posix(),
    }


def _real_summary(report: dict, work_dir: Path) -> dict:
    volume = report["data_volume"]
    duplicate = report["duplicate_rate"]
    completeness = report["completeness"]
    acceptance = report["acceptance"]
    return {
        "mode": "openalex",
        "synthetic": report["synthetic"],
        "transport_mode": report["runtime"]["transport_mode"],
        "collector_clock": report["runtime"]["collector_clock"],
        "effective_outputs": volume["effective_outputs"],
        "by_type": volume["effective_outputs_by_type"],
        "public_outputs": volume["public_outputs"],
        "non_public_outputs": volume["non_public_outputs"],
        "source_records_base": volume["source_records_fetched_base"],
        "source_records_incremental": volume["source_records_fetched_incremental"],
        "source_records_refetched": volume["source_records_refetched"],
        "duplicate_source_record_ratio": duplicate["collection_stage"]["duplicate_source_record_ratio"],
        "completeness_rate": completeness["completeness_rate"],
        "cells_valid": completeness["cells_valid"],
        "cells_total": completeness["cells_total"],
        "retry_count": report["collector"]["retry_count"],
        "incremental_outbox_events": report["incremental"]["incremental_outbox_events"],
        "refetch_idempotent": report["incremental"]["refetch_idempotent"],
        "index_mode": report["index"]["index_mode"],
        "index_documents": report["index"]["stats"]["documents"],
        "publish_real": report["policy"]["publish_real"],
        "acceptance_all_passed": all(acceptance.values()),
        "failed_acceptance": [key for key, value in acceptance.items() if not value],
        "report": (work_dir / "report.md").as_posix(),
        "report_json": (work_dir / "report.json").as_posix(),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        prog="python -m bulk",
        description="C2-03 采集→清洗/去重→归并入库→本地投影索引→报告（默认合成；真实源需人工批准配置）")
    parser.add_argument("--mode", choices=("synthetic", "openalex"), default="synthetic",
                        help="运行模式：synthetic（默认，合成验收）或 openalex（真实公开源正式链路）")
    parser.add_argument("--work-dir", default=None,
                        help="本地运行产物目录（默认 synthetic=build/c2-03，openalex=build/c2-03-real，已被 gitignore）")
    parser.add_argument("--manifest", default="data-plane/config/c2-03-synthetic-catalog.json",
                        help="合成来源清单路径（仅 synthetic 模式）")
    parser.add_argument("--config", default="data-plane/config/c2-03-openalex.json",
                        help="真实源配置路径（仅 openalex 模式）")
    parser.add_argument("--template", default="docs/05-构件设计/database/es/mappings/asp_outputs.template.json",
                        help="成果索引模板路径")
    parser.add_argument("--allow-failed-acceptance", action="store_true",
                        help="验收核对未全部通过时仍以 0 退出（仅用于本地调试）")
    args = parser.parse_args(argv)
    work_dir = Path(args.work_dir or _default_work_dir(args.mode))
    if args.mode == "openalex":
        report = run_real_pipeline(work_dir=work_dir, config_path=Path(args.config), template_path=Path(args.template))
        summary = _real_summary(report, work_dir)
    else:
        report = run_pipeline(work_dir, Path(args.manifest), Path(args.template))
        summary = _synthetic_summary(report, work_dir)
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    if not summary["acceptance_all_passed"] and not args.allow_failed_acceptance:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
