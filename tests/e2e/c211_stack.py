"""C2-11 隔离验证入口。必须从全新项目运行，执行结束保留诊断数据。"""
import json
import subprocess
import os

from c211_fixture import ROOT, OUT, COMPOSE, prepare


def run(*args):
    subprocess.run(args, cwd=ROOT, check=True)


def main():
    if not __debug__:
        raise RuntimeError("回归要求启用断言")
    OUT.mkdir(exist_ok=True, parents=True)
    os.environ["ASP_WEB_PORT"] = "18082"
    services = "web gateway auth search output stats admin scholar es etl".split()
    images = {name: {"image": "scholaris-b2-" + name + ":latest"} for name in services}
    (OUT / "images.json").write_text(json.dumps({"services": images}), encoding="utf8")
    if subprocess.check_output([*COMPOSE, "ps", "-aq"], cwd=ROOT).strip():
        raise RuntimeError("项目已存在，请在独占的新环境运行")
    if subprocess.check_output(["docker", "volume", "ls", "-q", "--filter",
                                "label=com.docker.compose.project=scholaris-b2-c211"]).strip():
        raise RuntimeError("项目卷已存在，请使用干净的 Docker 环境")
    if (OUT / "evidence.jsonl").exists():
        raise RuntimeError("请先归档上次的 evidence.jsonl")
    run(*COMPOSE, "up", "--no-build", "-d", "--wait", "mysql", "redis", "rabbitmq", "es")
    run(*COMPOSE, "run", "--rm", "--no-deps", "-T", "-e", "C211_ISOLATED=scholaris-b2",
        "-v", f"{ROOT}/tests/e2e/c211_seed.py:/case/seed.py:ro",
        "-v", f"{ROOT}/data-plane/config/c2-03-synthetic-catalog.json:/case/catalog.json:ro",
        "etl", "python", "/case/seed.py")
    verify()


def verify():
    case = prepare()
    dc = [*COMPOSE, "-f", str(OUT / "case.json")]
    run(*dc, "up", "--no-build", "-d", "--wait", "--wait-timeout", "480")
    states = subprocess.check_output([*dc, "ps", "--format", "{{.Service}} {{.Health}}"], cwd=ROOT).decode().splitlines()
    print(json.dumps(states), flush=True)
    assert len(states) == 13 and all(row.endswith(" healthy") for row in states)
    run(*dc, "exec", "-T", "-e", "ASP_STATS_MOCK=true", "stats", "java",
        "-Dloader.main=com.asp.stats.infrastructure.PublishStats", "-cp", "app.jar",
        "org.springframework.boot.loader.launch.PropertiesLauncher")
    from c211_gateway import check
    check(*case)


if __name__ == "__main__":
    main()
