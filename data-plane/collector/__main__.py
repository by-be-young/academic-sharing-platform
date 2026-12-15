"""命令行运行合成演示或重放既有 JSONL 回执。"""
import argparse
import json
import time
from pathlib import Path

from collector.replay import Replay
from collector.scheduler.engine import Engine
from collector.scheduler.worker import Worker
from collector.sources import load_registry
from collector.sources.synthetic import SyntheticSource
from commons.config import Settings


def main() -> None:
    parser = argparse.ArgumentParser(description="SCHOLARIS SYNTHETIC collector（仅本地合成数据）")
    commands = parser.add_subparsers(dest="command", required=True)
    demo = commands.add_parser("demo")
    demo.add_argument("--output", type=Path, default=Path("build/collector/synthetic-receipts.jsonl"))
    demo.add_argument("--virtual-clock", action="store_true", help="仅合成来源使用虚拟时钟快速复现")
    replay = commands.add_parser("replay")
    replay.add_argument("path", type=Path)
    replay.add_argument("--db", type=Path, default=Path("build/collector/replay.sqlite3"))
    args = parser.parse_args()
    if args.command == "replay":
        print(json.dumps(Replay(args.db).run(args.path), ensure_ascii=False, indent=2))
        return
    settings = Settings()
    virtual_time = [1796342400.0]  # 2026-12-04T00:00:00Z；仅合成演示。
    engine = Engine(settings, clock=(lambda: virtual_time[0]) if args.virtual_clock else time.time)
    source = load_registry(settings.registry_path).get("synthetic-paper")
    synthetic = SyntheticSource(Path(source.mock_data_ref))
    worker = Worker(engine, source, synthetic)
    engine.create("synthetic-demo", source, list(synthetic.pages), "synthetic-trace", source.config_version)
    while True:
        task = engine.get("synthetic-demo")
        if task.state in {"SUCCESS", "FAILED", "STOPPED"}:
            break
        delay = worker.step(task.task_id)
        if args.virtual_clock:
            virtual_time[0] += max(delay, 0.01)
        elif delay:
            time.sleep(delay)
    engine.export(args.output)
    task = engine.get("synthetic-demo")
    print(json.dumps({"synthetic": True, "state": task.state, "resultStatus": task.result_status,
                      "fetched": task.fetched, "failed": task.failed, "downstreamAvailable": False,
                      "receipts": args.output.as_posix()}, ensure_ascii=False))


if __name__ == "__main__":
    main()
