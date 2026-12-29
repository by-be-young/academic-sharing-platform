"""为单机 Compose 项目保留最近 7 个 UTC 日备份与 4 个 ISO 周备份。"""
from __future__ import annotations

import argparse
from datetime import date, datetime, timezone
import os
import re
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]


def archive(folder: Path, today: date, command: list[str]) -> None:
    """只在导出成功后替换同日、同周快照，失败时保留上次结果。"""
    folder.mkdir(parents=True, exist_ok=True, mode=0o700)
    daily = folder / f"daily-{today.isoformat()}.sql"
    weekly = folder / f"weekly-{today.strftime('%G-W%V')}.sql"
    with tempfile.TemporaryDirectory(dir=folder) as staging:
        temp = Path(staging) / "dump.sql"
        with temp.open("xb") as stream:
            subprocess.run(command, stdout=stream, cwd=ROOT, check=True)
        if not temp.stat().st_size:
            raise ValueError("数据库导出为空")
        temp.chmod(0o600)
        link = Path(staging) / "weekly.sql"
        os.link(temp, link)
        temp.replace(daily)
        link.replace(weekly)
    for pattern, keep in ((r"daily-\d{4}-\d{2}-\d{2}\.sql", 7), (r"weekly-\d{4}-W\d{2}\.sql", 4)):
        # 仅清理对应项目专用目录中的历史备份，保留最新的可用日期。
        files = [p for p in folder.iterdir() if re.fullmatch(pattern, p.name) and p.is_file() and not p.is_symlink()]
        for old in sorted(files, reverse=True)[keep:]:
            old.unlink()
    print(f"OK {daily.name} {weekly.name} {daily.stat().st_size} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stack", choices=["ecs", "stage2"])
    parser.add_argument("destination", type=Path, help="仓库外的加密存储目录，文件系统需支持硬链接")
    args = parser.parse_args()
    target = (args.destination / f"scholaris-{args.stack}").resolve()
    if target == ROOT or ROOT in target.parents:
        parser.error("备份目录必须位于仓库外")
    if args.stack == "ecs":
        config, env = "infra/deploy/docker-compose.yml", "infra/deploy/.env"
    else:
        config, env = "infra/compose/stage2/compose.yaml", ".stage2.local/runtime.env"
    # 密码仅在容器内展开，输出二进制流，避免终端转码。
    archive(target, datetime.now(timezone.utc).date(), [
        "docker", "compose", "-f", config, "--env-file", env, "exec", "-T", "mysql", "sh", "-ec",
        'export MYSQL_PWD="$MYSQL_PASSWORD"; exec mysqldump -u"$MYSQL_USER" '
        '--single-transaction --no-tablespaces --set-gtid-purged=OFF "$MYSQL_DATABASE"',
    ])
