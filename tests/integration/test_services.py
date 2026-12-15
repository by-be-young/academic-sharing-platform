"""首阶段基础设施、认证、采集、ETL 与检索验收。"""
from urllib.request import urlopen

from integration.fixtures import APPLICANT, COLLECTION, EXPECTED_TITLE, OUTPUT, record


def test_isolated_dependencies(gateway, database):
    checks = {
        "gateway": "http://gateway:8080/health/ready",
        "minio": "http://minio:9000/minio/health/ready",
    }
    for name, url in checks.items():
        with urlopen(url, timeout=5) as reply:
            assert reply.status == 200
            record("dependency-health", service=name, status=reply.status)
    # Redis 由后续真实刷新轮换验证，MySQL 和 RabbitMQ 由独占工厂及全链路验证。


def test_auth_login_refresh_logout_and_authorization(gateway):
    session = gateway.login(APPLICANT)
    before = gateway.request("auth-me", "/api/v1/auth/me", session=session).require(200)
    assert before["accountId"] == "1001" and before["permissions"] == []
    gateway.request("auth-forged-header", COLLECTION,
                    headers={"X-User-Id": "1003", "X-User-Permissions": "collection:manage"}).require(401)
    gateway.request("auth-forbidden-admin", COLLECTION, session=session).require(403)
    gateway.request("auth-bad-csrf", "/api/v1/auth/refresh", method="POST",
                    headers={**session.refresh_headers(), "X-CSRF-Token": "wrong"}).require(403)
    reply = gateway.request("auth-refresh", "/api/v1/auth/refresh", method="POST", headers=session.refresh_headers())
    renewed = gateway.read_session(reply)
    assert renewed.cookie != session.cookie
    gateway.request("auth-logout", "/api/v1/auth/logout", method="POST", headers=renewed.refresh_headers()).require(200)
    gateway.request("auth-revoked-token", "/api/v1/auth/me", session=renewed).require(401)


def test_collection_six_states(collected):
    assert collected.states == {"PENDING", "RUNNING", "RETRYING", "SUCCESS", "FAILED", "STOPPED"}


def test_etl_facts_and_transactional_outbox(ingested):
    assert len(ingested) == 2
    assert any(row["aggregate_id"] == OUTPUT and row["aggregate_version"] == 2 for row in ingested)


def test_index_projection_via_gateway(projected):
    assert projected["id"] == OUTPUT
    assert projected["title"] == EXPECTED_TITLE
