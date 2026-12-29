"""在部署主机启动一次性成果写入环境。控制通道断开时销毁本次项目及卷。"""
import base64
import json
import math
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile

MIGRATIONS = [
    "infra/db/migration/V1__baseline.sql",
    "services/scholar-service/db/migration/V2__claim_workflow.sql",
    "services/output-service/db/migration/V3__portal_output_fields.sql",
]


def seed_sql() -> str:
    """分批填充与线上四类总量一致的合成主表和扩展，避免复制生产内容。"""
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
    SELECT CAST(SUBSTRING(username,7) AS UNSIGNED),username,username FROM sys_user;
INSERT INTO sch_scholar_institution SELECT id,1 FROM sch_scholar;
INSERT INTO clm_claim_request(id,account_id,scholar_id,status,submitted_at)
    SELECT s.id,u.id,s.id,'approved',UTC_TIMESTAMP() FROM sys_user u JOIN sch_scholar s ON s.name_norm=u.username;
INSERT INTO clm_portal_grant(id,claim_id,account_id,scholar_id,granted_at)
    SELECT id,id,account_id,scholar_id,UTC_TIMESTAMP() FROM clm_claim_request;
SELECT COUNT(*) FROM clm_portal_grant;
"""


def fixture(version: str, folder: Path) -> None:
    image = {"before": "pre-hot-20261229", "after": "hot-next"}[version]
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
                     ASP_AUTH_BOOTSTRAP_ENABLED="false", ASP_AUTH_REGISTRATION_ENABLED="true")),
        "scholar": dict(image="scholaris-scholar:" + image, environment=dict(shared, **db,
                        ASP_SCHOLAR_BIND="0.0.0.0", ASP_AUTH_SERVICE_URL="http://auth:8081",
                        ASP_CLAIM_PRIVATE_KEY=base64.b64encode(secrets.token_bytes(32)).decode())),
        "gateway": dict(image="scholaris-gateway:latest", environment=dict(shared, ASP_GATEWAY_BIND="0.0.0.0",
                        ASP_SCHOLAR_URL="http://scholar:8082")),
        "proxy": dict(image="scholaris-web:latest", ports=["127.0.0.1::8080"],
                      volumes=[f"{proxy}:/etc/nginx/conf.d/default.conf:ro"], depends_on=["gateway"],
                      networks=["default", "loopback"]),
    }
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
        times = []
        for line in compose("logs", "--no-log-prefix", "proxy").splitlines():
            if line.startswith("measure 201 "):
                times.append(round(float(line.split()[2])*1000))
        times.sort()
        gateway = {f"p{n}": times[math.ceil(len(times)*n/100)-1] for n in (50, 95, 99)} if times else {}
        print(json.dumps(dict(checks=checks, gatewayMs=dict(n=len(times), **gateway))), flush=True)
        if list(checks.values()) != [expected]*8 + [0]:
            raise RuntimeError("事务数量或命名锁异常")
    finally:
        compose("down", "-v", "--timeout", "5")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as directory:
        fixture(sys.argv[1], Path(directory))
