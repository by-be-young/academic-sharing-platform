"""第二阶段整合隔离部署。密钥仅在本地生成，备份和恢复使用二进制流。"""
import argparse
import base64
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import tempfile
import sys

ROOT = Path(__file__).resolve().parents[1]
CONFIG = ROOT / "infra/compose/stage2"
LOCAL = ROOT / ".stage2.local"


def main() -> None:
    """恢复只允许新建的隔离演练项目，避免覆盖主项目。"""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["init", "config", "build", "up", "ps", "logs", "down",
                                           "backup", "restore", "rebuild", "stop-drill"])
    parser.add_argument("--version", type=int)
    args = parser.parse_args()
    LOCAL.mkdir(exist_ok=True)
    env = LOCAL / "runtime.env"
    if args.action == "init":
        if not env.exists():
            with os.fdopen(os.open(env, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as f:
                for line in (CONFIG / "env.example").read_text(encoding="utf8").splitlines():
                    key, value = line.split("=", 1)
                    print(key, value or base64.b64encode(secrets.token_bytes(32)).decode(), sep="=", file=f)
        return
    drill = args.action in ("restore", "stop-drill")
    project = "scholaris-stage2-drill" if drill else "scholaris-stage2"
    command = ["docker", "compose", "--env-file", str(env), "-p", project, "-f", str(CONFIG / "compose.yaml")]

    def run(*options: str, stdin=None, stdout=None) -> None:
        subprocess.run([*command, *options], cwd=ROOT, check=True, stdin=stdin, stdout=stdout)

    backup = LOCAL / "asp.sql"
    mysql = ["exec", "-T", "mysql", "sh", "-ec"]
    login = 'export MYSQL_PWD="$MYSQL_PASSWORD"; '
    if args.action == "build":
        # 只打包声明的构建输入，排除 Git、运行密钥和本机缓存。
        with tempfile.TemporaryDirectory(dir=LOCAL) as stage:
            for rule in (CONFIG / "Dockerfile.dockerignore").read_text(encoding="utf8").splitlines():
                if not rule.startswith("!"):
                    continue
                for path in ROOT.glob(rule[1:].replace("dist/**", "dist/**/*")):
                    if path.is_file() and not any(part.endswith(".local") for part in path.parts) and not path.name.startswith(".env"):
                        dest = Path(stage) / path.relative_to(ROOT)
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copyfile(path, dest)
            shutil.copyfile(CONFIG / "Dockerfile", Path(stage) / "infra/compose/stage2/Dockerfile")
            os.environ["ASP_BUILD_CONTEXT"] = stage
            run("build")
    elif args.action == "backup":
        temp = backup.with_suffix(".part")
        with temp.open("wb") as stream:
            run(*mysql, login + "mysqldump -uasp --single-transaction --no-tablespaces --set-gtid-purged=OFF asp",
                stdout=stream)
        temp.replace(backup)
    elif args.action == "restore":
        if not backup.is_file() or not backup.stat().st_size:
            parser.error("请先执行 backup")
        if subprocess.check_output([*command, "ps", "-aq"]).strip():
            parser.error("演练实例已存在，请先核对演练结果")
        run("up", "-d", "--wait", "mysql")
        with backup.open("rb") as stream:
            run(*mysql, login + "mysql -uasp asp", stdin=stream)
        run(*mysql, login + """mysql -uasp asp -e "SHOW TABLES; SELECT COUNT(*) FROM out_output" """)
    elif args.action == "rebuild":
        if not args.version or args.version < 2:
            parser.error("请传入未使用的 --version，首次重建从 2 开始")
        run("exec", "-T", "etl", "python", "-m", "etl.index", "rebuild",
            "--template", "template.json", "--version", str(args.version))
    elif args.action == "stop-drill":
        run("down", "-v")
    else:
        options = {"up": ["up", "-d", "--wait", "--wait-timeout", "360"],
                   "config": ["config", "--quiet"], "logs": ["logs", "--tail=300"]}
        run(*options.get(args.action, [args.action]))


if __name__ == "__main__":
    try:
        main()
    except (subprocess.CalledProcessError, OSError) as error:
        print("操作失败，请检查 Docker、构建产物、环境文件及 ps/logs。", file=sys.stderr)
        sys.exit(getattr(error, "returncode", 1))
