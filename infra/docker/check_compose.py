"""使用样例配置离线检查三套 Compose 及其引用的仓库文件。"""
from __future__ import annotations

import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
STACKS = {
    "infra/compose/docker-compose.dev.yml": ".env.example",
    "infra/compose/stage2/compose.yaml": "infra/compose/stage2/env.example",
    "infra/deploy/docker-compose.yml": "infra/deploy/.env.example",
}


def check_stack(compose: str, template: str) -> None:
    """隔离宿主机业务变量，只向 Compose 传入样例，避免在日志中展开配置。"""
    env = {k: v for k, v in os.environ.items() if not k.startswith(("ASP_", "COMPOSE_"))}
    # 全栈模板的空值由 stage2.py init 随机生成，静态检查无需生成运行密钥。
    if template.endswith("/env.example"):
        for line in (ROOT / template).read_text(encoding="utf-8").splitlines():
            if line.startswith("ASP_") and line.endswith("="):
                env[line[:-1]] = "compose-check"
    result = subprocess.run(
        ["docker", "compose", "--env-file", template, "-f", compose,
         "--profile", "*", "config", "--format", "json"],
        cwd=ROOT, env=env, stdout=subprocess.PIPE, check=True,
    )
    services = json.loads(result.stdout)["services"]
    for name, service in services.items():
        if build := service.get("build"):
            dockerfile = Path(build["context"]) / build.get("dockerfile", "Dockerfile")
            if not dockerfile.is_file():
                raise ValueError(f"{name} 的构建上下文中缺少 {dockerfile.name}")
            module = build.get("args", {}).get("MODULE")
            if module and not (ROOT / "services" / module / "pom.xml").is_file():
                raise ValueError(f"{name} 的 Maven 模块不存在：{module}")
        for volume in service.get("volumes", []):
            if volume["type"] != "bind":
                continue
            # 证书和 ACME 目录由 ECS 部署脚本准备。
            source = Path(volume["source"])
            if source in (ROOT / "infra/deploy/certs", ROOT / "infra/deploy/acme-webroot"):
                continue
            if not source.exists():
                raise ValueError(f"{name} 缺少挂载源 {source.name}")
    print(f"PASS {compose} ({len(services)} services)")


if __name__ == "__main__":
    for path, example in STACKS.items():
        try:
            check_stack(path, example)
        except (OSError, ValueError, subprocess.CalledProcessError) as error:
            sys.exit(f"FAIL {path}: {error}")
