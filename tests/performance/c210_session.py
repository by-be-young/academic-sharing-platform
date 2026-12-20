"""使用一次性 Compose 项目复验网关、认证、会话撤销与限流，日志只输出检查结果。"""
import json
from pathlib import Path
import secrets
import subprocess
import time
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


def main() -> None:
    """仅在新建的测试库初始化临时账号，使用当前 Maven 产物。"""
    project = "c210-" + secrets.token_hex(6)
    password = secrets.token_hex(16)
    db_key = secrets.token_hex(16)
    origin = "https://c210.invalid"
    shared = dict(ASP_AUTH_JWT_SECRET=secrets.token_hex(32), ASP_SERVICE_TOKEN=secrets.token_hex(32))
    baseline = Path("infra/db/migration/V1__baseline.sql").resolve()
    services = {
        "mysql": dict(image="mysql:8.0.45", environment=dict(MYSQL_DATABASE="asp", MYSQL_USER="asp",
                      MYSQL_PASSWORD=db_key, MYSQL_RANDOM_ROOT_PASSWORD="yes"),
                      volumes=[f"{baseline}:/docker-entrypoint-initdb.d/01.sql:ro"],
                      healthcheck=dict(test=["CMD-SHELL", "MYSQL_PWD=$$MYSQL_PASSWORD mysql -h127.0.0.1 -uasp asp -e 'SELECT id FROM sys_user LIMIT 0'"],
                                       interval="3s", retries=40)),
        "redis": dict(image="redis:7.4-alpine"),
    }
    for name, module in (("auth", "auth-service"), ("gateway", "gateway")):
        jar, = Path("services", module, "target").glob(f"{module}-*.jar")
        services[name] = dict(working_dir="/", image="eclipse-temurin:25-jre-jammy", command=["java", "-jar", "app.jar"],
                              volumes=[f"{jar.resolve()}:/app.jar:ro"], environment=shared.copy())
    services["auth"]["depends_on"] = {"mysql": {"condition": "service_healthy"}}
    services["auth"]["environment"].update(
        ASP_AUTH_BIND="0.0.0.0", ASP_REDIS_HOST="redis", ASP_AUTH_ALLOWED_ORIGINS=origin,
        ASP_DB_URL="jdbc:mysql://mysql:3306/asp?allowPublicKeyRetrieval=true&sslMode=DISABLED",
        ASP_DB_USER="asp", ASP_DB_PASSWORD=db_key, ASP_AUTH_BOOTSTRAP_ENABLED="true",
        ASP_AUTH_BOOTSTRAP_USERNAME="sample210", ASP_AUTH_BOOTSTRAP_PASSWORD=password,
        ASP_AUTH_LOGIN_FAILURE_LIMIT="3")
    services["gateway"]["environment"].update(ASP_GATEWAY_BIND="0.0.0.0", ASP_AUTH_URL="http://auth:8081")
    services["gateway"]["ports"] = ["127.0.0.1::8080"]

    def compose(*args: str) -> str:
        return subprocess.run(["docker", "compose", "-p", project, "-f", "-", *args],
                              input=json.dumps({"services": services}), text=True,
                              stdout=subprocess.PIPE, check=True).stdout

    try:
        compose("up", "-d")
        base = "http://" + compose("port", "gateway", "8080").strip()
        verify(base, password, origin, project)
    finally:
        compose("down", "-v")


def verify(base: str, password: str, origin: str, project: str) -> None:
    """通过网关核对状态码、刷新轮换和日志中是否出现测试敏感值。"""
    def call(path: str, expected: int, headers: dict | None = None, body: dict | None = None) -> tuple[Any, Any]:
        data = None if body is None else json.dumps(body).encode()
        request = Request(base + "/api/v1/" + path, data, {"Content-Type": "application/json", **(headers or {})})
        try:
            response = urlopen(request, timeout=8)
        except HTTPError as error:
            response = error
        with response:
            assert response.status == expected, (path, response.status, expected)
            print(path, expected)
            return json.load(response).get("data"), response.headers

    for _ in range(60):
        try:
            session, headers = call("auth/login", 200, body={"username": "sample210", "password": password})
            break
        except (URLError, AssertionError, ConnectionError):
            time.sleep(1)
    else:
        raise RuntimeError("认证服务未就绪")
    token = session["accessToken"]
    cookie = headers["Set-Cookie"].split(";")[0]
    call("auth/me", 200, {"Authorization": "Bearer " + token})
    call("auth/me", 401)
    call("admin/collection/tasks", 401)
    refresh = {"Cookie": cookie, "Origin": origin, "X-CSRF-Token": session["csrfToken"]}
    call("auth/refresh", 403, {**refresh, "X-CSRF-Token": "invalid"}, {})
    renewed, headers = call("auth/refresh", 200, refresh, {})
    updated = headers["Set-Cookie"].split(";")[0]
    assert updated != cookie
    call("auth/logout", 200, {"Cookie": updated, "Origin": origin, "X-CSRF-Token": renewed["csrfToken"]}, {})
    call("auth/me", 401, {"Authorization": "Bearer " + renewed["accessToken"]})
    for expected in (401, 401, 401, 429):
        _, headers = call("auth/login", expected, body={"username": "sample210", "password": "invalid-fixture"})
    assert int(headers["Retry-After"]) > 0
    for service in ("auth", "gateway"):
        logs = subprocess.check_output(["docker", "logs", f"{project}-{service}-1"],
                                       stderr=subprocess.STDOUT, timeout=20)
        assert b"status=429" in logs
        for value in (password, token, session["csrfToken"], cookie.split("=", 1)[1],
                      updated.split("=", 1)[1], renewed["accessToken"], renewed["csrfToken"]):
            if value.encode() in logs:
                raise AssertionError(f"{service} 日志含测试敏感值")
    print("session and log checks passed")


if __name__ == "__main__":
    main()
