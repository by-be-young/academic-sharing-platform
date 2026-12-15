package com.asp.scholar;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 申诉：仅驳回或超期申请可申诉，一次一审，批准后授资格。 */
class AppealHttpTest extends ClaimHttpFixture {

    @Test
    void appealAfterRejectionAndReviewThroughHttp() throws Exception {
        String claim = ready(ALICE, 10, "appeal-base");
        assertEquals("rejected", data(review(claim, REVIEWER, 1, "reject", true, true, true), 200)
                .path("status").asText());

        String evidence = upload(ALICE, "appeal-file", pdf(120));
        var appeal = post("/api/v1/claims/" + claim + "/appeals", ALICE, null, JSON.writeValueAsString(Map.of(
                "version", 2, "reason", "补充了新的身份材料", "evidenceIds", List.of(evidence))));
        JsonNode created = data(appeal, 201);
        assertEquals("/api/v1/claim-appeals/" + created.path("id").asText(),
                appeal.headers().firstValue("Location").orElseThrow());
        assertEquals(claim, created.path("claimId").asText());
        assertEquals("pending_review", created.path("status").asText());
        assertEquals("补充了新的身份材料", created.path("reason").asText());
        assertEquals(evidence, created.path("evidenceIds").get(0).asText());
        assertEquals(1, created.path("version").asInt());
        assertTrue(created.path("reviewReason").isNull());

        assertEquals(40904, error(post("/api/v1/claims/" + claim + "/appeals", ALICE, null,
                JSON.writeValueAsString(Map.of("version", 2, "reason", "重复申诉",
                        "evidenceIds", List.of(evidence)))), 409));
        assertEquals(40901, error(post("/api/v1/claims/" + claim + "/appeals", ALICE, null,
                JSON.writeValueAsString(Map.of("version", 1, "reason", "版本过期",
                        "evidenceIds", List.of(evidence)))), 409));

        String mine = "/api/v1/claim-appeals/mine";
        assertEquals(1, data(get(mine, ALICE), 200).path("total").asInt());
        assertEquals(0, data(get(mine, BOB), 200).path("total").asInt());
        assertEquals(40301, error(get("/api/v1/admin/claim-appeals", ALICE), 403));
        JsonNode queue = data(get("/api/v1/admin/claim-appeals", REVIEWER), 200);
        assertEquals(1, queue.path("total").asInt());
        assertEquals(created.path("id").asText(), queue.path("items").get(0).path("id").asText());
        assertEquals(0, data(get("/api/v1/admin/claim-appeals?status=approved", REVIEWER), 200)
                .path("total").asInt());

        String appealId = created.path("id").asText();
        String reviewPath = "/api/v1/admin/claim-appeals/" + appealId + "/review";
        assertEquals(40301, error(post(reviewPath, ALICE, null, JSON.writeValueAsString(Map.of(
                "version", 1, "decision", "approve", "reason", NOTE,
                "checkClear", true, "checkValid", true, "checkConsistent", true))), 403));
        JsonNode approved = data(post(reviewPath, REVIEWER, null, JSON.writeValueAsString(Map.of(
                "version", 1, "decision", "approve", "reason", NOTE,
                "checkClear", true, "checkValid", true, "checkConsistent", true))), 200);
        assertEquals("approved", approved.path("status").asText());
        assertEquals(NOTE, approved.path("reviewReason").asText());
        assertEquals(40903, error(post(reviewPath, REVIEWER, null, JSON.writeValueAsString(Map.of(
                "version", 2, "decision", "reject", "reason", NOTE,
                "checkClear", true, "checkValid", true, "checkConsistent", true))), 409));

        assertEquals(1, count("clm_portal_grant"));
        assertEquals("appeal", scalar("SELECT request_kind FROM clm_claim_request WHERE id=" + appealId));
        assertEquals(1, number("SELECT COUNT(*) FROM clm_claim_material WHERE claim_id=" + appealId + " AND removed=FALSE"));
        assertEquals(3, number("SELECT COUNT(*) FROM sys_audit_log WHERE action LIKE 'claim.appeal.%'"));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE action='claim.appeal.approved'"));
    }

    @Test
    void appealRejectsUnfinishedClaim() throws Exception {
        String pending = submit(ALICE, "appeal-pending", body(10, List.of(), null, List.of()), 201)
                .path("id").asText();
        String evidence = upload(ALICE, "appeal-pending-file", pdf(90));
        assertEquals(40904, error(post("/api/v1/claims/" + pending + "/appeals", ALICE, null,
                JSON.writeValueAsString(Map.of("version", 1, "reason", "尚未驳回",
                        "evidenceIds", List.of(evidence)))), 409));
        assertEquals(0, number("SELECT COUNT(*) FROM clm_claim_request WHERE request_kind='appeal'"));
    }
}