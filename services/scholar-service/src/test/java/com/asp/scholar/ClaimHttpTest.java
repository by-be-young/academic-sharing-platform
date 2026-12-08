package com.asp.scholar;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.asp.scholar.application.ClaimService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.*;
import org.slf4j.LoggerFactory;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClaimHttpTest extends ClaimHttpFixture {
    private Logger root;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void captureLogs() {
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logs = new ListAppender<>();
        logs.start();
        root.addAppender(logs);
    }

    @AfterEach
    void detachLogs() {
        if (logs != null) {
            root.detachAppender(logs);
            logs.stop();
        }
    }

    @Test
    void snapshotSupplementAndThreeChecksThroughHttp() throws Exception {
        JsonNode pending = submit(ALICE, "collect", body(10, List.of(), null, List.of("101")), 201);
        String claim = pending.path("id").asText();
        assertEquals("pending_conditions", pending.path("status").asText());
        assertFalse(pending.path("missingConditions").isEmpty());
        assertFalse(pending.has("contactEmail"));
        assertEquals(0, data(get("/api/v1/admin/claims", REVIEWER), 200).path("total").asInt());

        Object due = scalar("SELECT conditions_due_at FROM clm_claim_request");
        String evidence = upload(ALICE, "collect-file", pdf(200));
        assertEquals(40301, error(get("/api/v1/claim-evidence/" + evidence, REVIEWER), 403));
        assertEquals(200, get("/api/v1/claim-evidence/" + evidence, ALICE).statusCode());
        assertEquals(40901, error(supplement(claim, "supp", 2, evidence), 409));
        JsonNode ready = data(supplement(claim, "supp", 1, evidence), 200);
        assertEquals(claim, ready.path("id").asText());
        assertEquals(2, ready.path("version").asInt());
        assertEquals("pending_review", ready.path("status").asText());
        assertEquals(due, scalar("SELECT conditions_due_at FROM clm_claim_request"));
        assertEquals(ready, data(supplement(claim, "supp", 1, evidence), 200));
        assertEquals(40904, error(supplement(claim, "new-supp", 2, evidence), 409));

        execute("UPDATE out_output SET title='修改后'");
        execute("DELETE FROM out_output_author");
        JsonNode detail = details(claim, ALICE);
        assertEquals(NAME, detail.path("applicantName").asText());
        assertTrue(detail.path("institution").isNull());
        assertEquals(EMAIL, detail.path("contactEmail").asText());
        assertEquals("101", detail.path("selectedOutputIds").get(0).asText());
        assertEquals(evidence, detail.path("evidence").get(0).path("id").asText());
        assertEquals(detail, reviewerDetails(claim));
        assertEquals(40301, error(get("/api/v1/claims/" + claim, BOB), 403));
        assertEquals(40301, error(get("/api/v1/claim-evidence/" + evidence, BOB), 403));

        var contents = get("/api/v1/claim-evidence/" + evidence, REVIEWER);
        assertEquals("application/pdf", contents.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("no-store", contents.headers().firstValue("Cache-Control").orElseThrow());
        assertFalse(contents.headers().firstValue("Content-Disposition").orElseThrow().contains(PHOTO));
        assertArrayEquals(pdf(200), contents.body());

        assertEquals(40301, error(review(claim, SELF, 2, "approve", true, true, true), 403));
        assertEquals(40901, error(review(claim, REVIEWER, 1, "approve", true, true, true), 409));
        for (int index = 0; index < 3; index++) {
            assertEquals(42201, error(review(claim, REVIEWER, 2, "approve", index != 0, index != 1, index != 2), 422));
        }
        assertEquals(0, count("clm_claim_review"));
        assertEquals(0, count("clm_portal_grant"));

        JsonNode approved = data(review(claim, REVIEWER, 2, "approve", true, true, true), 200);
        assertEquals("approved", approved.path("status").asText());
        assertEquals(NOTE, approved.path("reviewReason").asText());
        assertEquals(1, count("clm_claim_review"));
        assertEquals(1, count("clm_portal_grant"));
        assertEquals(1, number("SELECT COUNT(*) FROM clm_claim_review WHERE check_clear AND check_valid AND check_consistent"));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE action='claim.approved' AND actor_id=3"));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE action='claim.supplemented' AND actor_id=1"));
        assertEquals(3, count("evt_outbox"));
        assertFalse(scalar("SELECT applicant_snapshot FROM clm_claim_request").toString().contains(EMAIL));
        try (var files = Files.list(privateRoot)) {
            for (Path file : files.toList()) {
                assertFalse(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(PDF_MARKER));
            }
        }
        assertNoLeaks();
    }

    @Test
    void exactFileSizeAndBothSidesOfSupplementTotal() throws Exception {
        assertEquals(41501, error(sendUpload(ALICE, "invalid", "not-pdf".getBytes(StandardCharsets.UTF_8)), 415));
        assertEquals(41501, error(sendUpload(ALICE, "empty", new byte[0]), 415));
        assertEquals(41301, error(sendUpload(ALICE, "over", pdf(5_000_001)), 413));
        String claim = submit(ALICE, "collect", body(10, List.of(), null, List.of()), 201).path("id").asText();
        String a = upload(ALICE, "a", pdf(5_000_000));
        String b = upload(ALICE, "b", pdf(5_000_000));
        String c = upload(ALICE, "c", pdf(5_000_000));
        String d = upload(ALICE, "d", pdf(4_999_961));
        String small = upload(ALICE, "little", pdf(40));
        assertEquals(41301, error(claim(ALICE, "submit-limit", body(20, List.of(a,b,c,d,small), null, List.of())), 413));
        assertEquals(41301, error(supplement(claim, "limit", 1, a, b, c, d, small), 413));
        assertEquals(1, details(claim, ALICE).path("version").asInt());
        assertEquals(0, number("SELECT COUNT(*) FROM clm_claim_material WHERE claim_id IS NOT NULL"));

        String exact = upload(ALICE, "exact", pdf(4_999_960));
        assertEquals("pending_review", data(supplement(claim, "limit", 1, a, b, c, exact, small), 200)
                .path("status").asText());
        assertEquals(20_000_000, number("SELECT SUM(byte_size) FROM clm_claim_material WHERE claim_id IS NOT NULL"));
    }

    @Test
    void formatsFollowBytesInsteadOfMultipartType() throws Exception {
        JsonNode jpeg = data(sendUpload(ALICE, "jpg", new byte[]{(byte) 255,(byte) 216,(byte) 255,(byte) 217}), 201);
        JsonNode png = data(sendUpload(ALICE, "png", new byte[]{(byte) 137,80,78,71,13,10,26,10}), 201);
        assertEquals("image/jpeg", jpeg.path("mediaType").asText());
        assertEquals("image/png", png.path("mediaType").asText());
    }

    @Test
    void supplementUsesFinalListAndRemovedEvidenceCannotBeReused() throws Exception {
        String claim = submit(ALICE, "collect", body(10, List.of(), null, List.of()), 201).path("id").asText();
        String kept = upload(ALICE, "keep", pdf(80));
        String removed = upload(ALICE, "remove", pdf(80));
        String added = upload(ALICE, "add", pdf(80));
        // 模拟旧版本已绑定部分材料、依然待补件的申请。
        execute("UPDATE clm_claim_material SET claim_id=" + claim + ",bound_at=created_at,delete_after=NULL WHERE id IN ("
                + kept + "," + removed + ")");
        assertEquals("pending_review", data(supplement(claim, "replace", 1, kept, added), 200).path("status").asText());
        assertEquals(2, details(claim, ALICE).path("evidence").size());
        assertEquals(40401, error(get("/api/v1/claim-evidence/" + removed, ALICE), 404));
        assertEquals(42201, error(claim(ALICE, "reuse", body(20, List.of(removed), null, List.of())), 422));
    }

    @Test
    void idempotencyAndBusinessMergeAndCandidateValidation() throws Exception {
        String evidence = upload(ALICE, "upload-replay", pdf(100));
        assertEquals(evidence, upload(ALICE, "upload-replay", pdf(100)));
        assertEquals(40902, error(sendUpload(ALICE, "upload-replay", pdf(101)), 409));
        assertEquals(42201, error(claim(ALICE, "create", body(10, List.of(evidence), null, List.of("102"))), 422));
        assertEquals(42201, error(claim(ALICE, "create", body(10, List.of(evidence), null, List.of("103"))), 422));
        assertEquals(40301, error(claim(BOB, "create", body(10, List.of(evidence), null, List.of())), 403));
        String request = body(10, List.of(evidence), null, List.of("101"));
        JsonNode first = submit(ALICE, "create", request, 201);
        assertEquals(first, submit(ALICE, "create", request, 201));
        assertEquals(40902, error(claim(ALICE, "create", body(20, List.of(), null, List.of())), 409));
        assertEquals(first, submit(ALICE, "other-key", request, 200));
        assertEquals(42201, error(claim(ALICE, "reused", body(20, List.of(evidence), null, List.of())), 422));
        assertEquals(1, count("clm_claim_request"));
        assertEquals(1, count("clm_claim_material"));
        JsonNode page = data(get("/api/v1/claims/mine?size=999", ALICE), 200);
        assertEquals(1, page.path("total").asInt());
        assertEquals(100, page.path("size").asInt());
    }

    @Test
    void rejectionPromotesHeldApplicantAndPreservesHistoricalReason() throws Exception {
        String original = ready(ALICE, 10, "first");
        String other = ready(BOB, 10, "second");
        assertEquals("held", reviewerDetails(other).path("queueState").asText());
        assertEquals(40904, error(review(other, REVIEWER, 1, "approve", true, true, true), 409));
        assertEquals("rejected", data(review(original, REVIEWER, 1, "reject", true, false, false), 200).path("status").asText());
        assertEquals(40903, error(review(original, REVIEWER, 1, "reject", true, false, false), 409));
        assertEquals("normal", reviewerDetails(other).path("queueState").asText());
        assertEquals(2, reviewerDetails(other).path("version").asInt());
        assertEquals(40901, error(review(other, REVIEWER, 1, "approve", true, true, true), 409));
        assertEquals(42201, error(claim(ALICE, "missing-old", body(10, List.of(), null, List.of())), 422));
        assertEquals(40301, error(claim(BOB, "forged-old", body(10, List.of(), original, List.of())), 403));
        String fresh = upload(ALICE, "fresh", pdf(120));
        JsonNode next = submit(ALICE, "reapply", body(10, List.of(fresh), original, List.of()), 201);
        String newId = next.path("id").asText();
        assertNotEquals(original, newId);
        assertEquals("held", next.path("queueState").asText());
        assertEquals(original, reviewerDetails(newId).path("previousApplicationId").asText());
        assertEquals(NOTE, reviewerDetails(original).path("reviewReason").asText());
        assertEquals("approved", data(review(other, REVIEWER, 2, "approve", true, true, true), 200).path("status").asText());
    }

    @Test
    void competitionNeverGrantsSameScholarTwice() throws Exception {
        String first = ready(ALICE, 10, "rival1");
        String other = ready(BOB, 10, "rival2");
        var pair = race(() -> review(first, REVIEWER, 1, "approve", true, true, true),
                        () -> review(other, REVIEWER, 1, "approve", true, true, true));
        assertEquals(List.of(200, 409), pair.stream().map(HttpResponse::statusCode).toList());
        assertEquals(1, count("clm_portal_grant"));
        assertEquals(1, count("clm_claim_review"));
        assertEquals(40905, error(claim(ALICE, "new-portal", body(20, List.of(), null, List.of())), 409));
    }

    @Test
    void crossPortalCompetitionAndRepeatedDecisionProduceOneGrant() throws Exception {
        String first = ready(ALICE, 10, "one");
        String other = ready(ALICE, 20, "two");
        var pair = race(() -> review(first, REVIEWER, 1, "approve", true, true, true),
                        () -> review(other, REVIEWER, 1, "approve", true, true, true));
        assertEquals(List.of(200, 409), pair.stream().map(HttpResponse::statusCode).sorted().toList());
        HttpResponse<byte[]> blocked = pair.stream().filter(r -> r.statusCode() == 409).findFirst().orElseThrow();
        assertEquals(40905, error(blocked, 409));
        assertEquals(1, count("clm_portal_grant"));
        assertEquals(1, count("clm_claim_review"));

        String pending = pair.getFirst().statusCode() == 200 ? other : first;
        long otherScholar = pair.getFirst().statusCode() == 200 ? 20 : 10;
        assertEquals(40905, error(claim(ALICE, "resubmit-other", body(otherScholar, List.of(), null, List.of())), 409));
        var decisions = race(() -> review(pending, REVIEWER, 1, "reject", false, false, false),
                             () -> review(pending, REVIEWER, 1, "reject", false, false, false));
        assertEquals(List.of(200, 409), decisions.stream().map(HttpResponse::statusCode).sorted().toList());
        assertEquals(40903, error(decisions.stream().filter(r -> r.statusCode() == 409).findFirst().orElseThrow(), 409));
    }

    @Test
    void failedAuditRollsBackReviewAndGrant() throws Exception {
        String claim = ready(ALICE, 10, "rollback");
        execute("ALTER TABLE sys_audit_log ADD CONSTRAINT fixture_audit_failure CHECK (action <> 'claim.reviewed')");
        try {
            assertEquals(50301, error(review(claim, REVIEWER, 1, "approve", true, true, true), 503));
            assertEquals("pending_review", details(claim, ALICE).path("status").asText());
            assertEquals(0, count("clm_claim_review"));
            assertEquals(0, count("clm_portal_grant"));
            assertEquals(0, count("evt_outbox"));
        } finally {
            execute("ALTER TABLE sys_audit_log DROP " + (MYSQL == null ? "CONSTRAINT" : "CHECK") + " fixture_audit_failure");
        }
        assertEquals("approved", data(review(claim, REVIEWER, 1, "approve", true, true, true), 200).path("status").asText());
    }

    @Test
    void expiredUnboundAndReviewedMaterialsAreDeniedAndRemoved() throws Exception {
        String unbound = upload(ALICE, "orphan", pdf(150));
        String active = ready(BOB, 10, "terminal");
        String bound = details(active, BOB).path("evidence").get(0).path("id").asText();
        data(review(active, REVIEWER, 1, "reject", false, false, false), 200);
        String after90 = MYSQL == null ? "DATEADD('DAY',90,r.reviewed_at)" : "DATE_ADD(r.reviewed_at, INTERVAL 90 DAY)";
        assertEquals(1, number("SELECT COUNT(*) FROM clm_claim_material m JOIN clm_claim_review r ON r.claim_id=m.claim_id "
                + "WHERE m.delete_after=" + after90));
        Path boundFile = privateRoot.resolve(scalar("SELECT object_key FROM clm_claim_material WHERE id=" + bound).toString());
        assertTrue(Files.exists(boundFile));
        execute("UPDATE clm_claim_material SET delete_after='2020-01-01 00:00:00'");
        assertEquals(40401, error(get("/api/v1/claim-evidence/" + unbound, ALICE), 404));
        assertEquals(40401, error(get("/api/v1/claim-evidence/" + bound, REVIEWER), 404));
        assertTrue(details(active, BOB).path("evidence").isEmpty());
        app.getBean(ClaimService.class).prunePrivateData();
        assertEquals(0, count("clm_claim_material"));
        assertFalse(Files.exists(boundFile));
    }

    @Test
    void expiredApplicationCannotSupplementOrReenterReview() throws Exception {
        String claim = submit(ALICE, "will-expire", body(10, List.of(), null, List.of()), 201).path("id").asText();
        execute("UPDATE clm_claim_request SET conditions_due_at='2020-01-01 00:00:00' WHERE id=" + claim);
        String evidence = upload(ALICE, "unbound-after-expiry", pdf(90));
        assertEquals(40904, error(supplement(claim, "expired-supplement", 1, evidence), 409));
        assertEquals("expired", details(claim, ALICE).path("status").asText());
        assertEquals(0, data(get("/api/v1/admin/claims", REVIEWER), 200).path("total").asInt());
        assertEquals(0, number("SELECT COUNT(*) FROM clm_claim_material WHERE claim_id IS NOT NULL"));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE action='claim.expired' AND actor_id IS NULL"));
    }

    @Test
    void invalidInputsAndForgedIdentityNeverWriteStateOrLogPayload() throws Exception {
        assertEquals(40101, error(get("/api/v1/admin/claims", null), 401));
        assertEquals(40301, error(get("/api/v1/admin/claims", ALICE), 403));
        assertEquals(40001, error(claim(ALICE, "bad", "{\"secret\":\"" + EMAIL), 400));
        assertEquals(40001, error(claim(ALICE, null, body(10, List.of(), null, List.of())), 400));
        assertEquals(40001, error(get("/api/v1/claims/mine?page=secret", ALICE), 400));
        assertEquals(0, count("clm_claim_request"));
        assertEquals(0, count("clm_idempotency"));
        assertNoLeaks();
    }

    @Test
    void mysqlReturnsRetryAfterDuringSameKeyTransaction() throws Exception {
        Assumptions.assumeTrue(MYSQL != null, "使用 MySQL 时验证 GET_LOCK 与 Retry-After");
        String scope = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest("[1,\"submit\",\"busy\"]".getBytes(StandardCharsets.UTF_8)));
        try (var conn = db(); var statement = conn.createStatement()) {
            statement.executeQuery("SELECT GET_LOCK('" + scope + "',0)").close();
            var blocked = claim(ALICE, "busy", body(10, List.of(), null, List.of()));
            assertEquals(40906, error(blocked, 409));
            assertEquals("1", blocked.headers().firstValue("Retry-After").orElseThrow());
        }
        submit(ALICE, "busy", body(10, List.of(), null, List.of()), 201);
    }

    private void assertNoLeaks() throws Exception {
        String messages = String.join("\n", logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
        assertTrue(messages.contains("status="));
        var secrets = List.of(NAME, EMAIL, PHOTO, NOTE, PDF_MARKER, ALICE, SELF, REVIEWER);
        for (String secret : secrets) {
            assertFalse(messages.contains(secret), "公开日志含有测试敏感值");
        }
        try (var conn = db(); var statement = conn.createStatement();
             var records = statement.executeQuery("SELECT detail,before_value,after_value FROM sys_audit_log")) {
            while (records.next()) {
                String audit = records.getString(1) + records.getString(2) + records.getString(3);
                for (String secret : secrets) {
                    assertFalse(audit.contains(secret), "审计摘要含有测试敏感值");
                }
            }
        }
    }
}
