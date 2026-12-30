"""在部署主机启动一次性成果写入环境。控制通道断开时销毁本次项目及卷。"""
import base64
import json
import math
from pathlib import Path
import secrets
import subprocess
from datetime import datetime, timezone
from time import monotonic
import tempfile

MIGRATIONS = [
    "infra/db/migration/V1__baseline.sql",
    "services/scholar-service/db/migration/V2__claim_workflow.sql",
    "services/output-service/db/migration/V3__portal_output_fields.sql",
]


def seed_sql() -> str:
    """分批填充与首轮百万条基线同分布的合成主表和扩展，避免复制生产内容。"""
    sql = """
    INSERT INTO col_source(id,name,robots_allowed,license,rate_limit,config_version)
        VALUES(1,'example.org',TRUE,'fixture',1,'test');
    INSERT INTO sch_institution(id,name,name_norm) VALUES(1,'Fixture','fixture');
    CREATE TABLE digits(n INT PRIMARY KEY);
    INSERT INTO digits VALUES(0),(1),(2),(3),(4),(5),(6),(7),(8),(9);
    CREATE TEMPORARY TABLE seq(n INT PRIMARY KEY);
    INSERT INTO seq SELECT 1+a.n+10*b.n+100*c.n+1000*d.n FROM digits a
        CROSS JOIN digits b CROSS JOIN digits c CROSS JOIN digits d;
    """
    start = 0
    for kind, total in (("paper", 406354), ("patent", 197882), ("project", 197882), ("award", 197882)):
        extra, value = (",award_name", ",'Fixture'") if kind == "award" else ("", "")
        for offset in range(0, total, 10000):
            size = min(10000, total - offset)
            sql += f"""
            INSERT INTO out_output(id,output_type,title,title_norm,related_year,date_precision,is_public,is_simulated)
                SELECT n+{start},'{kind}',concat('Fixture ',n+{start}),concat('fixture ',n+{start}),
                       2025,'year',TRUE,TRUE FROM seq WHERE n<={size} ORDER BY n;
            INSERT INTO out_{kind}(output_id{extra}) SELECT n+{start}{value} FROM seq WHERE n<={size} ORDER BY n;
            """
            start += size
    return sql + "SELECT COUNT(*) FROM out_output;"


GRANTS = """
INSERT INTO sch_scholar(id,display_name,name_norm)
    SELECT CAST(SUBSTRING(username,7) AS UNSIGNED),username,username FROM sys_user WHERE username LIKE 'author%';
INSERT INTO sch_scholar_institution SELECT id,1 FROM sch_scholar;
INSERT INTO clm_claim_request(id,account_id,scholar_id,status,submitted_at)
    SELECT s.id,u.id,s.id,'approved',UTC_TIMESTAMP() FROM sys_user u JOIN sch_scholar s ON s.name_norm=u.username;
INSERT INTO clm_portal_grant(id,claim_id,account_id,scholar_id,granted_at)
    SELECT id,id,account_id,scholar_id,UTC_TIMESTAMP() FROM clm_claim_request;
SELECT COUNT(*) FROM clm_portal_grant;
"""


def seed_admin(folder: Path) -> None:
    """与部署版 FileStore 结构一致，一百条治理记录和对应审计。"""
    folder.mkdir()
    created = datetime.now(timezone.utc).isoformat()
    items = {}
    audits = []
    for i in range(100):
        key = str(i + 1)
        value = dict(id=key, kind="duplicate", status="pending", objectId=key, version=1,
                     evidence=dict(kind="snapshot", referenceId=key, summary="Fixture"))
        items[key] = dict(value=value, actors=["9000001"], createdAt=created)
        audits.append(dict(id=key, traceId="fixture-" + key, actorType="account", actorId="9000001",
                           action="governance.preview", objectType="governance", objectId=key,
                           result="success", createdAt=created))
    (folder / "admin.json").write_text(json.dumps(dict(items=items, audits=audits)))
    # 目录位于仅部署账号可访问的临时父目录，容器 UID 需要创建锁文件和原子替换。
    folder.chmod(0o777)


def fixture(folder: Path) -> None:
    # 在临时容器中覆盖应用包，生产镜像与宿主部署目录保持原样。
    scholar_jar, = Path(__file__).resolve().parent.glob("scholar-service-*.jar")
    admin = folder / "state"
    seed_admin(admin)
    admin_password = input()
    project = "output-test-" + secrets.token_hex(6)
    password = secrets.token_hex(24)
    db = dict(ASP_DB_USER="asp", ASP_DB_PASSWORD=password,
              ASP_DB_URL="jdbc:mysql://mysql:3306/asp?connectionTimeZone=UTC&allowPublicKeyRetrieval=true&sslMode=DISABLED")
    shared = dict(ASP_AUTH_JWT_SECRET=secrets.token_hex(32), ASP_SERVICE_TOKEN=secrets.token_hex(32),
                  ASP_AUTH_URL="http://auth:8081")
    # 随机前缀使错误转发至其他服务的请求无法匹配业务路径。
    proxy = folder / "default.conf"
    proxy.write_text("""
    log_format write_time '$http_x_phase $status $upstream_response_time';
    upstream test_gateway { server gateway:8080; keepalive 100; }
    server {
        listen 8080;
        access_log /dev/stdout write_time;
        location /PROJECT/ {
            proxy_pass http://test_gateway/;
            proxy_http_version 1.1;
            proxy_set_header Host localhost;
            proxy_set_header Connection "";
        }
    }
    """.replace("PROJECT", project))
    mounts = [f"{Path(path).resolve(strict=True)}:/docker-entrypoint-initdb.d/{i}.sql:ro"
              for i, path in enumerate(MIGRATIONS)]
    services = {
        "mysql": dict(image="docker.1panel.live/library/mysql:8.0.45", volumes=mounts,
                      environment=dict(MYSQL_DATABASE="asp", MYSQL_USER="asp", MYSQL_PASSWORD=password,
                                       MYSQL_ROOT_PASSWORD=secrets.token_hex(24)),
                      healthcheck=dict(test=["CMD-SHELL", "MYSQL_PWD=$$MYSQL_PASSWORD mysql -h127.0.0.1 -uasp asp -e 'SELECT keywords FROM out_output LIMIT 0'"],
                                       interval="2s", retries=50)),
        "redis": dict(image="docker.1panel.live/library/redis:7.4-alpine"),
        "auth": dict(image="scholaris-auth:latest", environment=dict(shared, **db, ASP_AUTH_BIND="0.0.0.0",
                     ASP_AUTH_ALLOWED_ORIGINS="https://fixture.invalid", ASP_REDIS_HOST="redis",
                     ASP_AUTH_BOOTSTRAP_ENABLED="true", ASP_AUTH_REGISTRATION_ENABLED="true",
                     ASP_AUTH_BOOTSTRAP_USERNAME="fixtureadmin", ASP_AUTH_BOOTSTRAP_PASSWORD=admin_password)),
        "scholar": dict(image="scholaris-scholar:latest", volumes=[f"{scholar_jar}:/app/app.jar:ro"], environment=dict(shared, **db,
                        ASP_SCHOLAR_BIND="0.0.0.0", ASP_AUTH_SERVICE_URL="http://auth:8081",
                        ASP_CLAIM_PRIVATE_KEY=base64.b64encode(secrets.token_bytes(32)).decode())),
        "admin": dict(image="scholaris-admin:latest", volumes=[f"{admin}:/fixture"],
                      environment=dict(shared, **db, ASP_ADMIN_BIND="0.0.0.0", ASP_ADMIN_STATE="/fixture/admin.json",
                                       ASP_ADMIN_ISOLATED_GOVERNANCE="true", ASP_AUTH_BASE_URL="http://auth:8081")),
        "gateway": dict(image="scholaris-gateway:latest", environment=dict(shared, ASP_GATEWAY_BIND="0.0.0.0",
                        ASP_ADMIN_URL="http://admin:8085", ASP_SCHOLAR_URL="http://scholar:8082")),
        "proxy": dict(image="scholaris-web:latest", ports=["127.0.0.1::8080"],
                      volumes=[f"{proxy}:/etc/nginx/conf.d/default.conf:ro"], depends_on=["gateway"],
                      networks=["default", "loopback"]),
    }
    # 只用已与运行版本核对的标签，部署变更时终止测试。
    for name in ("admin", "gateway", "scholar", "auth"):
        deployed = subprocess.check_output(["docker", "inspect", "-f", "{{.Image}}", "scholaris-" + name + "-1"])
        image = subprocess.check_output(["docker", "image", "inspect", "-f", "{{.Id}}", services[name]["image"]])
        if image != deployed:
            raise RuntimeError(name + " 镜像版本不一致")
    config = json.dumps(dict(services=services, networks={"default": {"internal": True}, "loopback": {}}))

    def compose(*args: str) -> str:
        return subprocess.run(["docker", "compose", "--progress", "quiet", "-p", project, "-f", "-", *args],
                              input=config, text=True, stdout=subprocess.PIPE, check=True).stdout.strip()

    def sql(query: str) -> str:
        return subprocess.run(["docker", "exec", "-i", mysql, "sh", "-c",
                               'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -NBr -uroot asp'],
                              input=query, text=True, stdout=subprocess.PIPE, check=True).stdout.strip()

    try:
        compose("up", "-d", "--pull", "never", "--wait", "mysql", "redis")
        mysql = compose("ps", "-q", "mysql")
        compose("up", "-d", "--pull", "never")
        if sql(seed_sql()) != "1000000":
            raise RuntimeError("隔离基线数量异常")
        port = int(compose("port", "proxy", "8080").split(":")[-1])
        print(json.dumps(dict(port=port, project=project, baseline=1000000)), flush=True)
        if input() != "grant" or sql(GRANTS) != "100":
            raise RuntimeError("隔离授权数量异常")
        print('{"grants":100}', flush=True)
        expected = int(input())
        counts = sql("""
            SELECT (SELECT COUNT(*) FROM out_output)-1000000,
                   (SELECT COUNT(*) FROM out_paper)+(SELECT COUNT(*) FROM out_patent)
                    +(SELECT COUNT(*) FROM out_project)+(SELECT COUNT(*) FROM out_award)-1000000,
                   (SELECT COUNT(*) FROM out_output_author),(SELECT COUNT(*) FROM out_output_author_institution),
                   (SELECT COUNT(*) FROM out_output_source),(SELECT COUNT(*) FROM out_source_ref),
                   (SELECT COUNT(*) FROM sys_audit_log WHERE action='output.create' AND after_value->>'$.linked'='true'),
                   (SELECT COUNT(*) FROM clm_idempotency WHERE http_status=201),
                   (SELECT COUNT(*) FROM performance_schema.metadata_locks WHERE OBJECT_TYPE='USER LEVEL LOCK');
        """)
        checks = dict(zip(["outputs", "extensions", "authors", "institutions", "sources", "refs",
                           "audits", "receipts", "heldLocks"], map(int, counts.split()), strict=True))
        phases = {"measure": [], "register": [], "login": [], "refresh": [], "governance": [], "audit": []}
        for line in compose("logs", "--no-log-prefix", "proxy").splitlines():
            fields = line.split()
            if len(fields) == 3 and fields[0] in phases and fields[1] in ("200", "201"):
                phases[fields[0]].append(round(float(fields[2])*1000))
        gateway = {}
        for phase, times in phases.items():
            times.sort()
            metrics = {f"p{n}": times[math.ceil(len(times)*n/100)-1] for n in (50, 95, 99)} if times else {}
            gateway[phase] = dict(n=len(times), **metrics)
        if list(checks.values()) != [expected]*8 + [0]:
            raise RuntimeError("事务数量或命名锁异常")
        # 只在本次生成的容器内做逻辑备份和异库恢复，备份随容器释放。
        start = monotonic()
        subprocess.run(["docker", "exec", mysql, "sh", "-ec",
                        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump --single-transaction --set-gtid-purged=OFF '
                        '-uroot asp > ./fixture.sql'], check=True)
        backup = monotonic() - start
        sql("CREATE DATABASE fixture_restore")
        start = monotonic()
        subprocess.run(["docker", "exec", mysql, "sh", "-ec",
                        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot fixture_restore < ./fixture.sql'], check=True)
        restored = monotonic()-start
        tables = ["out_output", "out_paper", "out_patent", "out_project", "out_award", "out_output_author",
                  "out_output_author_institution", "out_output_source", "out_source_ref", "sys_audit_log",
                  "clm_idempotency", "evt_outbox"]
        checksums = sql("CHECKSUM TABLE " + ",".join(schema+"."+table
                        for schema in ("asp","fixture_restore") for table in tables))
        values = [line.split()[-1] for line in checksums.splitlines()]
        if len(values)!=2*len(tables) or "NULL" in values or values[:len(tables)]!=values[len(tables):]:
            raise RuntimeError("隔离库恢复校验不一致")
        recovery = dict(backupSeconds=round(backup,3), restoreSeconds=round(restored,3), matchedTables=tables,
                        outboxRows=int(sql("SELECT COUNT(*) FROM evt_outbox")))
        print(json.dumps(dict(checks=checks, gatewayMs=gateway, recovery=recovery)), flush=True)
    finally:
        compose("down", "-v", "--timeout", "5")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as directory:
        fixture(Path(directory))
