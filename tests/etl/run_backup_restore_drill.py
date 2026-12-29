"""F2-02：仅对新建的合成源库和空恢复库演练，结果以 JSON 输出到标准输出。"""
import hashlib
import json
import os
import secrets
import socket
import sys
import subprocess
import tempfile
import time
from contextlib import ExitStack
from datetime import UTC, datetime
from pathlib import Path
from urllib.request import urlopen

from etl.clean import clean_batch
from etl.index.elasticsearch import Elasticsearch
from etl.index.operations import OutputIndex
from etl.merge import Merger
from etl.merge.database import Database
from etl.models import Receipt, SourceSpec

ROOT = Path(__file__).resolve().parents[2]
MYSQL = "mysql:8.0.45"
FLYWAY = "flyway/flyway:10-alpine"
ES = os.getenv("ASP_DRILL_ES_IMAGE", "scholaris/elasticsearch-ik:8.15.3")
TEMPLATE = ROOT / "docs/05-构件设计/database/es/mappings/asp_outputs.template.json"


def docker(*args: str) -> str:
    """仅返回本次命令的输出，不打印环境变量。"""
    return subprocess.check_output(["docker", *args], text=True, encoding="utf8").strip()


def start(stack: ExitStack, network: str, name: str, port: int, *args: str) -> int:
    """随机分配回环端口，以实际容器 ID 回收本轮临时资源。"""
    cid = docker("run", "-d", "--network", network, "--name", name,
                 "-p", f"127.0.0.1::{port}", *args)
    stack.callback(docker, "rm", "-fv", cid)
    return int(docker("port", cid, str(port)).split(":")[-1])


def mysql(stack: ExitStack, network: str, name: str) -> Database:
    """只接入刚创建的实例，等待初始化结束后的 TCP 服务。"""
    port = start(stack, network, name, 3306, "-e", "MYSQL_ROOT_PASSWORD", "-e",
                 "MYSQL_DATABASE=asp", MYSQL, "--default-authentication-plugin=mysql_native_password")
    os.environ.update(ASP_ETL_MYSQL_HOST="127.0.0.1", ASP_ETL_MYSQL_PORT=str(port),
                      ASP_ETL_MYSQL_USER="root", ASP_ETL_MYSQL_DATABASE="asp",
                      ASP_ETL_MYSQL_PASSWORD=os.environ["MYSQL_ROOT_PASSWORD"])
    for _ in range(120):
        if subprocess.run(["docker", "exec", "-e", "MYSQL_PWD", name, "mysql",
                           "-h127.0.0.1", "-uroot", "asp", "-e", "SELECT 1"],
                          capture_output=True).returncode == 0:
            return Database.from_env()
        time.sleep(1)
    raise TimeoutError(name)


def seed(network: str, source: str, database: Database) -> str:
    """使用项目 DDL、Flyway 基线及四类样本，后续冻结源库写入。"""
    scripts = ["infra/db/migration/V1__baseline.sql",
               "services/scholar-service/db/migration/V2__claim_workflow.sql",
               "infra/db/migration/V3__admin_governance_state.sql",
               "services/output-service/db/migration/V3__portal_output_fields.sql"]
    for i, path in enumerate(scripts):
        with (ROOT / path).open("rb") as sql:
            subprocess.run(["docker", "exec", "-i", "-e", "MYSQL_PWD", source,
                            "mysql", "-uroot", "asp"], input=sql.read(), stdout=subprocess.DEVNULL, check=True, timeout=120)
        if i == 0:
            info = docker("run", "--rm", "--network", network, "-e", "FLYWAY_PASSWORD",
                          FLYWAY, f"-url=jdbc:mysql://{source}/asp?allowPublicKeyRetrieval=true",
                          "-user=root", "-baselineVersion=1", "baseline")
    sample = json.loads((ROOT / "data-plane/samples/etl-four-types.json").read_text(encoding="utf8"))
    records = clean_batch(sample["records"], SourceSpec.model_validate(sample["source"]), formal=False)
    with database.transaction() as db:
        db.execute("INSERT INTO col_source (id,name,config_version) VALUES (9001,'SYNTHETIC','synthetic-v1')")
    Merger(database, formal=False, publish_synthetic=True).apply(records.records, Receipt.model_validate(sample["receipt"]))
    return next((line for line in info.splitlines() if "Flyway " in line), FLYWAY)


def counts(database: Database) -> dict[str, int]:
    """使用精确行数，包含 Flyway 历史、evt_outbox 和统计表。"""
    with database.transaction() as db:
        tables = db.all("SELECT table_name AS t FROM information_schema.tables "
                        "WHERE table_schema='asp' AND table_type='BASE TABLE' ORDER BY table_name")
        return {r["t"]: db.one(f"SELECT COUNT(*) AS n FROM `{r['t']}`")["n"] for r in tables}


def sample(port: int) -> dict:
    """走真实 search-service，比较命中标识和分面，排除每次变化的追踪号。"""
    results = {}
    for query in ["type=paper", "q=SYNTHETIC&facets=type"]:
        with urlopen(f"http://127.0.0.1:{port}/api/v1/search/outputs?{query}", timeout=10) as reply:
            body = json.load(reply)
        data = body["data"]
        results[query] = {"total": data["total"], "ids": sorted(x["id"] for x in data["items"]),
                          "facets": data.get("facets")}
        if body["code"] or not data["total"] or not data["items"]:
            raise ValueError(results)
    buckets = {item["value"]: item["count"] for item in data["facets"]["type"]}
    if (results["type=paper"]["total"] != 1 or data["total"] != 4 or
            buckets != {"paper": 1, "patent": 1, "project": 1, "award": 1}):
        raise ValueError(results)
    return results


def service(stack: ExitStack, endpoint: str, folder: Path) -> int:
    """用本次 ES 启动真实检索服务，退出时终止进程。"""
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    jar = ROOT / "services/search-service/target/search-service-0.1.0-SNAPSHOT.jar"
    log = folder / "search.log"
    process = stack.enter_context(subprocess.Popen(["java", "-jar", str(jar)],
        stdout=stack.enter_context(log.open("wb")), stderr=subprocess.STDOUT,
        env={**os.environ, "ASP_SEARCH_BIND": "127.0.0.1", "ASP_SEARCH_PORT": str(port),
             "ASP_SEARCH_CURSOR_KEY": secrets.token_hex(32), "ASP_ES_ENDPOINT": endpoint,
             "ASP_ES_USER": "", "ASP_ES_PASSWORD": ""}))
    stack.callback(process.terminate)
    for _ in range(90):
        if process.poll() is not None:
            raise RuntimeError(log.read_text(errors="replace")[-1200:])
        with socket.socket() as sock:
            if sock.connect_ex(("127.0.0.1", port)) == 0:
                return port
        time.sleep(1)
    raise TimeoutError("search-service")


def rebuild(database: Database, es: Elasticsearch, folder: Path, version: int) -> None:
    """成果命中还依赖学者认领状态，两种投影都从当前演练库重新发布。"""
    OutputIndex(database, es).rebuild(f"asp_outputs_v{version}", TEMPLATE, 200)
    (folder / "scholars.json").write_bytes(TEMPLATE.with_name("asp_scholars.template.json").read_bytes())
    subprocess.run([sys.executable, str(ROOT / "infra/compose/stage2/scholar_projection.py")],
                   cwd=folder, check=True, stdout=subprocess.DEVNULL,
                   env={**os.environ, "ASP_ES_ENDPOINT": es.endpoint, "ASP_ES_USER": "",
                        "ASP_ES_PASSWORD": "", "PYTHONPATH": str(ROOT / "data-plane") +
                        os.pathsep + os.getenv("PYTHONPATH", "")})
    if list(es.request("GET", "/_alias/asp_scholars")) != [f"asp_scholars_v{version}"]:
        raise ValueError("学者别名不符")


def main() -> None:
    """RPO 从一致性备份开始保守计时，RTO 包含新实例启动直至 HTTP 对账完成。"""
    network = "f202-" + secrets.token_hex(6)
    source, target = network + "-src", network + "-dst"
    password = secrets.token_hex(24)
    os.environ.update(MYSQL_ROOT_PASSWORD=password, MYSQL_PWD=password, FLYWAY_PASSWORD=password)
    report = {"commit": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
              "mysql": MYSQL, "es_image": ES, "times": {}}

    def mark(key: str) -> float:
        report["times"][key] = datetime.now(UTC).isoformat()
        return time.monotonic()

    with tempfile.TemporaryDirectory() as directory, ExitStack() as stack:
        docker("network", "create", network)
        stack.callback(docker, "network", "rm", network)
        port = start(stack, network, network + "-es", 9200, "-e", "discovery.type=single-node",
                     "-e", "xpack.security.enabled=false", "-e", "ES_JAVA_OPTS=-Xms512m -Xmx512m",
                     "-v", f"{ROOT / 'data/seeds/synonyms.txt'}:/usr/share/elasticsearch/config/analysis/synonyms.txt:ro", ES)
        endpoint = f"http://127.0.0.1:{port}"
        es = Elasticsearch(endpoint)
        db = mysql(stack, network, source)
        report["flyway"] = seed(network, source, db)
        before = report["before"] = counts(db)
        if before["out_output"] != 4 or before["flyway_schema_history"] < 1:
            raise ValueError(before)
        for _ in range(90):
            try:
                with urlopen(endpoint, timeout=3) as reply:
                    report["es"] = json.load(reply)["version"]["number"]
                break
            except OSError:
                time.sleep(1)
        else:
            raise TimeoutError("ES")
        rebuild(db, es, Path(directory), 1)
        search = service(stack, endpoint, Path(directory))
        report["baseline"] = sample(search)
        if es.active() != "asp_outputs_v1" or es.request("GET", "/asp_outputs/_count")["count"] != 4:
            raise ValueError("基线索引不符")
        dump = Path(directory) / "asp.sql"
        snapshot = mark("backup")
        with dump.open("wb") as stream:
            subprocess.run(["docker", "exec", "-e", "MYSQL_PWD", source, "mysqldump", "-uroot",
                            "--single-transaction", "--no-tablespaces", "--set-gtid-purged=OFF",
                            "--routines", "--events", "--triggers", "asp"], stdout=stream, check=True, timeout=180)
        report["backup_s"] = mark("dumped") - snapshot
        report["bytes"] = dump.stat().st_size
        with dump.open("rb") as stream:
            report["sha256"] = hashlib.file_digest(stream, "sha256").hexdigest()
        begin = mark("restore")
        restored = mysql(stack, network, target)
        with dump.open("rb") as stream:
            subprocess.run(["docker", "exec", "-i", "-e", "MYSQL_PWD", target, "mysql", "-uroot", "asp"],
                           input=stream.read(), check=True, timeout=180)
        ready = mark("ready")
        after = report["after"] = counts(restored)
        if before != after:
            raise ValueError((before, after))
        checked = mark("checked")
        rebuild(restored, es, Path(directory), 2)
        report["alias"] = es.active()
        report["docs"] = es.request("GET", "/asp_outputs/_count")["count"]
        if report["alias"] != "asp_outputs_v2" or report["docs"] != after["out_output"]:
            raise ValueError("恢复索引不符")
        indexed = mark("indexed")
        report["response"] = sample(search)
        if report["response"] != report["baseline"]:
            raise ValueError(report["response"])
        end = mark("verified")
        report.update(restore_s=ready-begin, check_s=checked-ready, rebuild_s=indexed-checked,
                      http_s=end-indexed, rto_s=end-begin, rpo_s=begin-snapshot)
        print(json.dumps(report, ensure_ascii=False, indent=2))
        if end-begin > 14400 or begin-snapshot > 86400:
            raise SystemExit("演练超过恢复目标")


if __name__ == "__main__":
    main()
