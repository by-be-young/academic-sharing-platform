"""从搜索结果打开门户与详情，通过真实账号完成认领。"""
from uuid import uuid4

from integration.fixtures import ADMIN, APPLICANT, EXPECTED_TITLE, OTHER, OUTPUT, SCHOLAR, SOURCE_ID, record, sql_read


def test_portal_and_output_detail(gateway, projected):
    assert projected["id"] == OUTPUT
    portal = gateway.request("public-portal", f"/api/v1/scholars/{SCHOLAR}").require(200)
    assert portal["scholar"]["id"] == SCHOLAR and portal["scholar"]["claimState"] == "unclaimed"
    assert portal["outputCounts"]["paper"] >= 1
    items = gateway.request("portal-outputs", f"/api/v1/scholars/{SCHOLAR}/outputs").require(200)["items"]
    assert any(item["id"] == OUTPUT and item["title"] == EXPECTED_TITLE for item in items)
    detail = gateway.request("public-output-detail", f"/api/v1/outputs/{OUTPUT}").require(200)
    assert detail["summary"]["id"] == OUTPUT and detail["summary"]["title"] == EXPECTED_TITLE
    assert any(author["scholarId"] == SCHOLAR and author["name"] == "验收学者" for author in detail["authorships"])
    assert "验收领域" in detail["fields"]
    assert any(source["sourceId"] == str(SOURCE_ID) and source["license"] == "CC0-1.0" for source in detail["sources"])
    gateway.request("owner-only-completeness", f"/api/v1/scholars/{SCHOLAR}/completeness").require(401)


def test_claim_workflow_and_permission_boundary(gateway, projected, database):
    assert projected["id"] == OUTPUT
    owner, other, reviewer = (gateway.login(user) for user in (APPLICANT, OTHER, ADMIN))
    assert "claim:review" in reviewer.identity["permissions"]
    path = "/api/v1/claims"
    submitted = gateway.request("claim-submit", path, method="POST", session=owner,
                                headers={"Idempotency-Key": uuid4().hex}, body={
                                    "scholarId": SCHOLAR, "evidenceIds": [], "previousApplicationId": None,
                                    "applicantName": "验收申请人", "institution": None,
                                    "contactEmail": "fixture@example.invalid", "statement": "测试专用合成申请",
                                    "selectedOutputIds": [OUTPUT],
                                }).require(201)
    assert submitted["status"] == "pending_conditions"
    claim_id = submitted["id"]
    gateway.request("claim-other-owner-denied", f"{path}/{claim_id}", session=other).require(403)
    gateway.request("claim-applicant-review-denied", f"/api/v1/admin/claims/{claim_id}", session=owner).require(403)

    boundary = "c110-pdf-boundary"
    material = b"%PDF-1.7\n% C110 synthetic evidence\n"
    upload = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="sample.pdf"\r\n'
              f'Content-Type: application/pdf\r\n\r\n'.encode() + material + f'\r\n--{boundary}--\r\n'.encode())
    evidence = gateway.request("claim-evidence-upload", "/api/v1/claim-evidence", method="POST", session=owner,
                               headers={"Idempotency-Key": uuid4().hex,
                                        "Content-Type": f"multipart/form-data; boundary={boundary}"}, body=upload).require(201)
    material_id = evidence["id"]
    ready = gateway.request("claim-supplement", f"{path}/{claim_id}/evidence", method="POST", session=owner,
                            headers={"Idempotency-Key": uuid4().hex},
                            body={"version": submitted["version"], "evidenceIds": [material_id]}).require(200)
    assert ready["status"] == "pending_review" and ready["id"] == claim_id

    loaded = gateway.request("claim-review-private-material", f"/api/v1/claim-evidence/{material_id}", session=reviewer)
    assert loaded.require(200) == material and loaded.headers["Cache-Control"] == "no-store"
    gateway.request("claim-deny-private-material", f"/api/v1/claim-evidence/{material_id}", session=other).require(403)
    review_path = f"/api/v1/admin/claims/{claim_id}/review"
    review_request = {"decision": "approve", "reason": "C1-10 合成材料核验通过",
                      "version": ready["version"], "checkClear": True, "checkValid": True, "checkConsistent": True}
    gateway.request("claim-incomplete-checks", review_path, method="POST", session=reviewer,
                    body={**review_request, "checkValid": False}).require(422)
    approved = gateway.request("claim-approved", review_path, method="POST", session=reviewer, body=review_request)
    assert approved.require(200)["status"] == "approved"
    with sql_read(database) as sql:
        sql.execute("SELECT COUNT(*) AS n FROM clm_portal_grant WHERE claim_id=%s AND account_id=1001 AND revoked_at IS NULL",
                    (claim_id,))
        assert sql.fetchone()["n"] == 1
        sql.execute("SELECT COUNT(*) AS n FROM sys_audit_log WHERE trace_id=%s AND action='claim.approved' AND actor_id=1003",
                    (approved.trace,))
        assert sql.fetchone()["n"] == 1
    bound = gateway.request("claim-authority-observed", "/api/v1/auth/me", session=owner).require(200)
    assert bound["scholarId"] == SCHOLAR
    portal = gateway.request("claim-portal-observed", f"/api/v1/scholars/{SCHOLAR}").require(200)
    assert portal["scholar"]["claimState"] == "claimed"
    record("claim-evidence", claimId=claim_id, scholarId=SCHOLAR, traceId=approved.trace, activeGrants=1)
