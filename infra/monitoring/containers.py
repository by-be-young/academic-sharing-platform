"""按 Compose 服务清单检查容器与资源使用，供主机上的定时任务调用。"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
STACKS = {
    "stage2": ("infra/compose/stage2/compose.yaml", ".stage2.local/runtime.env"),
    "ecs": ("infra/deploy/docker-compose.yml", "infra/deploy/.env"),
}


def run(*args: str) -> str:
    """只解析需要的 Docker 输出，避免将配置、命令行或容器日志带入告警。"""
    return subprocess.run(["docker", *args], cwd=ROOT, capture_output=True, text=True,
                          encoding="utf-8", check=True, timeout=30).stdout.strip()


def check(stack: str, cpu: float | None, memory: float | None) -> int:
    """同时检查缺失、退出、健康检查异常和资源超限的服务。"""
    config, env = STACKS[stack]
    compose = ("compose", "-f", config, "--env-file", env)
    expected = set(run(*compose, "config", "--services").splitlines())
    if not expected:
        raise ValueError("empty stack")
    raw = run(*compose, "ps", "--all", "--format", "json")
    rows = json.loads(raw) if raw.startswith("[") else [json.loads(line) for line in raw.splitlines()]
    running = {}
    failed = False
    for row in rows:
        name = row["Service"]
        if name not in expected:
            continue
        expected.remove(name)
        if row["State"] != "running" or row.get("Health") not in ("", None, "healthy"):
            print(f"ALERT {name}: {row['State']} {row.get('Health', '')}", file=sys.stderr)
            failed = True
        else:
            running[row["Name"]] = name
    for name in sorted(expected):
        print(f"ALERT {name}: missing", file=sys.stderr)
        failed = True
    if running:
        stats = run("stats", "--no-stream", "--format", "{{json .}}", *running)
        for line in stats.splitlines():
            row = json.loads(line)
            name = running.pop(row["Name"])
            used_cpu = float(row["CPUPerc"].rstrip("%"))
            used_mem = float(row["MemPerc"].rstrip("%"))
            alert = (cpu is not None and used_cpu >= cpu) or (memory is not None and used_mem >= memory)
            print(f"{'ALERT' if alert else 'OK'} {name} cpu={used_cpu}% memory={used_mem}%",
                  file=sys.stderr if alert else sys.stdout)
            failed |= alert
        for name in running.values():
            print(f"ALERT {name}: missing stats", file=sys.stderr)
            failed = True
    return int(failed)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stack", choices=STACKS)
    parser.add_argument("--cpu", type=float, help="容器 CPU 百分比告警值，单核为 100")
    parser.add_argument("--memory", type=float, help="容器内存百分比告警值")
    args = parser.parse_args()
    if args.cpu is not None and not 0 < args.cpu < float("inf"):
        parser.error("CPU 告警值必须为正数")
    if args.memory is not None and not 0 < args.memory <= 100:
        parser.error("内存告警值须大于 0 且不超过 100")
    try:
        sys.exit(check(args.stack, args.cpu, args.memory))
    except (OSError, ValueError, KeyError, subprocess.SubprocessError) as error:
        sys.exit(f"ALERT {args.stack}: {type(error).__name__}")
