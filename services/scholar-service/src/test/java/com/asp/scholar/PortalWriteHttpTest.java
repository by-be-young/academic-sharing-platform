package com.asp.scholar;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** C2-05 正常入口回归，核对授权、并发版本、幂等、事务回滚和前后值审计。 */
class PortalWriteHttpTest extends ClaimHttpFixture {
    private static final List<Map<String, Object>> LIVE_CONTRACT_RESPONSES = new ArrayList<>();

    @AfterAll
    static void writeLiveContractResponses() throws Exception {
        if (!LIVE_CONTRACT_RESPONSES.isEmpty()) {
            Path destination = Path.of("target", "c2-05-live-responses.json");
            Files.createDirectories(destination.getParent());
            Files.writeString(destination, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(LIVE_CONTRACT_RESPONSES));
        }
    }

    @BeforeEach
    void grantOwners() throws Exception {
        execute("INSERT INTO sch_field(id,code,name,taxonomy_version,depth) VALUES(1,'0812','计算机','v1',1)");
        grant(10, 1, 1001);
        grant(20, 2, 1002);
    }

    private static void grant(long scholar, long account, long id) throws Exception {
        execute("INSERT INTO clm_claim_request(id,account_id,scholar_id,status,queue_state,submitted_at) VALUES("
                + id + "," + account + "," + scholar + ",'approved','normal',CURRENT_TIMESTAMP)");
        execute("INSERT INTO clm_portal_grant(id,claim_id,account_id,scholar_id,granted_at) VALUES("
                + id + "," + id + "," + account + "," + scholar + ",CURRENT_TIMESTAMP)");
    }

    @Test
    void portalHandlesNullOrcidAndMonotonicFutureVersionWithCompleteAudit() throws Exception {
        execute("UPDATE sch_scholar SET updated_at='2099-01-01 00:00:00.000000' WHERE id=10");
        long version = portalVersion();
        var receipt = data(write("PATCH", "/10", ALICE, "portal", Map.of("version", version,
                "name", "新姓名", "researchFields", List.of("0812"))), 200);
        assertEquals(version + 1, receipt.path("version").asLong());
        assertEquals("新姓名", scalar("SELECT display_name FROM sch_scholar WHERE id=10"));
        assertEquals(1, count("sch_scholar_field"));
        assertEquals(1, count("sys_audit_log"));
        var before = audit("before_value");
        assertTrue(before.path("profile").get(0).path("orcid").isNull());
        assertEquals("0812", audit("after_value").path("researchFields").get(0).asText());
        error(write("PATCH", "/10", ALICE, "old", Map.of("version", version, "name", "覆盖")), 409);
        assertEquals(2, count("sys_audit_log"));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE result='version_conflict' AND before_value IS NULL AND after_value IS NULL"));
        data(write("PATCH", "/10", ALICE, "clear", JSON.readTree("{\"version\":"
                + receipt.path("version").asLong() + ",\"orcid\":null}")), 200);
    }

    @Test
    void enforcesOwnerRevocationAndRejectsSpoofedIdentity() throws Exception {
        long version = portalVersion();
        for (String user : List.of(BOB, REVIEWER)) {
            error(write("PATCH", "/10", user, "denied", Map.of("version", version, "name", "越权")), 403);
            error(write("PUT", "/10/visibility", user, "denied", visibility(version, "restricted")), 403);
            error(write("POST", "/10/outputs", user, "denied", output("paper")), 403);
            error(write("PATCH", "/10/outputs/101", user, "denied", Map.of("version", 1, "title", "越权")), 403);
            error(write("DELETE", "/10/outputs/101?version=1", user, "denied", null), 403);
            error(get("/api/v1/scholars/10/completeness", user), 403);
        }
        error(write("PATCH", "/10", null, "anonymous", Map.of("version", version, "name", "伪造")), 401);
        execute("UPDATE clm_portal_grant SET revoked_at=CURRENT_TIMESTAMP WHERE scholar_id=10");
        error(write("PATCH", "/10", ALICE, "revoked", Map.of("version", version, "name", "撤权")), 403);
        assertEquals(0, count("sys_audit_log"));
    }

    @Test
    void repeatsPortalReadsWithoutChangingFacts() throws Exception {
        // 可见性写操作另测幂等，这里只重复读取生效后的受限门户和维护建议。
        data(write("PUT", "/10/visibility", ALICE, "restrict", visibility(portalVersion(), "restricted")), 200);
        var before = portalVersion();
        var auditRows = count("sys_audit_log");
        var links = count("out_output_author");
        var paths = new ArrayList<>(List.of("", "/completeness"));
        // 独立 ES 环境由 run_c211_live.ps1 注入非空时间线，普通构建不访问共享索引。
        if ("1".equals(System.getenv("ASP_C211_PORTAL"))) paths.add("/timeline");
        for (String suffix : paths) {
            String url = "/api/v1/scholars/10" + suffix;
            var first = data(get(url, ALICE), 200);
            if (suffix.equals("/timeline")) {
                assertEquals(1, first.path("total").asInt());
                assertEquals("211", first.at("/items/0/id").asText());
            }
            assertEquals(first, data(get(url, ALICE), 200));
            error(get(url, BOB), 403);
        }
        assertEquals(before, portalVersion());
        assertEquals(links, count("out_output_author"));
        assertEquals(auditRows, count("sys_audit_log"));
    }

    @Test
    void wholeObjectVisibilityImmediatelyProtectsPortalListsAndCache() throws Exception {
        long version = portalVersion();
        var receipt = data(write("PUT", "/10/visibility", ALICE, "visibility", visibility(version, "restricted")), 200);
        for (String suffix : List.of("", "/outputs", "/timeline")) {
            error(get("/api/v1/scholars/10" + suffix, null), 403);
            error(get("/api/v1/scholars/10" + suffix, BOB), 403);
        }
        data(get("/api/v1/scholars/10", ALICE), 200);
        assertEquals("authorized_only", audit("before_value").path("claimEvidence").asText());
        assertEquals("restricted", audit("after_value").path("portalInformation").asText());
        error(write("PUT", "/10/visibility", ALICE, "fields", Map.of("version", receipt.path("version").asLong(),
                "portalInformation", "public", "claimEvidence", "authorized_only", "orcid", "restricted")), 400);
        error(write("PUT", "/10/visibility", ALICE, "evidence", Map.of("version", receipt.path("version").asLong(),
                "portalInformation", "public", "claimEvidence", "public")), 400);
        data(write("PUT", "/10/visibility", ALICE, "public", visibility(receipt.path("version").asLong(), "public")), 200);
        data(get("/api/v1/scholars/10", null), 200);
    }

    @Test
    void auditKeepsEmptyExtensionsAndTracksUnlink() throws Exception {
        String id = data(write("POST", "/10/outputs", ALICE, "create", output("paper")), 201).path("id").asText();
        var created = audit("after_value");
        assertTrue(created.path("linked").asBoolean());
        assertEquals(1, created.path("out_paper").size());
        for (String table : List.of("out_project", "out_patent", "out_award", "out_award_output", "out_award_recipient")) {
            assertEquals(JSON.createArrayNode(), created.get(table));
        }
        data(write("DELETE", "/10/outputs/" + id + "?version=1", ALICE, "unlink", null), 200);
        assertTrue(audit("before_value").path("linked").asBoolean());
        assertFalse(audit("after_value").path("linked").asBoolean(true));
    }

    @Test
    void createsAllTypesAndReplaysWithoutDuplicateWrites() throws Exception {
        for (String type : List.of("paper", "patent", "project", "award")) {
            var first = data(write("POST", "/10/outputs", ALICE, type, output(type)), 201);
            var replay = data(write("POST", "/10/outputs", ALICE, type, output(type)), 201);
            assertEquals(first, replay);
            String table = type.equals("paper") ? "out_paper" : "out_" + type;
            assertEquals(1, count(table));
            assertEquals(1, first.path("version").asLong());
        }
        assertEquals(4, count("sys_audit_log"));
        assertEquals(4, count("out_output_source"));
        var changed = output("paper");
        changed.put("title", "不同载荷");
        assertEquals(40902, error(write("POST", "/10/outputs", ALICE, "paper", changed), 409));
        execute("UPDATE clm_portal_grant SET revoked_at=CURRENT_TIMESTAMP WHERE scholar_id=10");
        error(write("POST", "/10/outputs", ALICE, "paper", output("paper")), 403);
    }

    @Test
    void sharedOutputUsesOneVersionAndUnlinkPreservesOtherAuthorsAndSources() throws Exception {
        String id = data(write("POST", "/10/outputs", ALICE, "new", output("paper")), 201).path("id").asText();
        execute("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES(999," + id + ",20,2)");
        var responses = race(
                () -> write("PATCH", "/10/outputs/" + id, ALICE, "a", Map.of("version", 1, "title", "甲修改")),
                () -> write("PATCH", "/20/outputs/" + id, BOB, "b", Map.of("version", 1, "title", "乙修改")));
        assertEquals(List.of(200, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
        assertEquals(2, number("SELECT version FROM out_output WHERE id=" + id));
        var unlink = data(write("DELETE", "/10/outputs/" + id + "?version=2", ALICE, "unlink", null), 200);
        assertEquals(3, unlink.path("version").asLong());
        assertEquals(unlink, data(write("DELETE", "/10/outputs/" + id + "?version=2", ALICE, "unlink", null), 200));
        assertEquals(1, number("SELECT COUNT(*) FROM out_output WHERE id=" + id));
        assertEquals(1, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + id));
        assertEquals(1, count("out_output_source"));
        error(write("PATCH", "/10/outputs/" + id, ALICE, "unlinked", Map.of("version", 3, "title", "越权")), 403);
        data(write("PATCH", "/20/outputs/" + id, BOB, "coauthor", Map.of("version", 3, "title", "乙继续维护")), 200);
    }

    @Test
    void auditCapturesSourcesAndPaperTextAndFailureRollsBackEverything() throws Exception {
        String id = data(write("POST", "/10/outputs", ALICE, "new", output("paper")), 201).path("id").asText();
        data(write("PATCH", "/10/outputs/" + id, ALICE, "details", Map.of("version", 1,
                "typeDetails", Map.of("type", "paper", "doi", "10.1/test", "venue", "新期刊"))), 200);
        assertEquals("测试摘要", scalar("SELECT abstract FROM out_paper WHERE output_id=" + id));
        data(write("PATCH", "/10/outputs/" + id, ALICE, "clear", JSON.readTree("{\"version\":2,\"abstract\":null}")), 200);
        assertNull(scalar("SELECT abstract FROM out_paper WHERE output_id=" + id));
        assertTrue(audit("after_value").has("out_output_source"));
        long audits = count("sys_audit_log");
        long version = portalVersion();
        error(write("PATCH", "/10", ALICE, "rollback", Map.of("version", version, "name", "回滚",
                "researchFields", List.of("does-not-exist"))), 422);
        assertEquals(version, portalVersion());
        assertEquals(audits, count("sys_audit_log"));
        assertEquals(0, number("SELECT COUNT(*) FROM sch_scholar WHERE display_name='回滚'"));
        data(write("PATCH", "/10", ALICE, "rollback", Map.of("version", version, "name", "重试")), 200);
    }

    @Test
    void completenessListsActionableFactsAndRefreshesAfterMaintenance() throws Exception {
        execute("UPDATE clm_claim_request SET selected_output_ids='[102]' WHERE id=1001");
        var completeness = data(get("/api/v1/scholars/10/completeness", ALICE), 200);
        assertEquals(1, completeness.size());
        assertEquals(5, completeness.path("missingItems").size());
        assertTrue(completeness.path("missingItems").toString().contains("unlinkedOutput"));
        assertTrue(completeness.path("missingItems").toString().contains("missingSource"));
        data(write("PATCH", "/10", ALICE, "complete", Map.of("version", portalVersion(),
                "orcid", "0000-0000-0000-000X", "researchFields", List.of("0812"))), 200);
        var after = data(get("/api/v1/scholars/10/completeness", ALICE), 200);
        assertEquals(3, after.path("missingItems").size());
        assertFalse(after.toString().contains("score"));
        assertFalse(after.toString().contains("rank"));
    }

    @Test
    void rejectsMalformedInputWithoutWriting() throws Exception {
        long version = portalVersion();
        for (Object body : List.of(Map.of("version", version + 0.5, "name", "小数"),
                Map.of("version", version, "name", 42), Map.of("version", version, "researchFields", List.of("0812", "0812")))) {
            error(write("PATCH", "/10", ALICE, "invalid", body), 400);
        }
        var body = output("paper");
        body.put("relatedDate", Map.of("value", "2026-02-30", "precision", "day"));
        error(write("POST", "/10/outputs", ALICE, "date", body), 400);
        body.put("relatedDate", Map.of("precision", "unknown"));
        error(write("POST", "/10/outputs", ALICE, "missing-date-value", body), 400);
        assertEquals(0, count("sys_audit_log"));
    }

    @Test
    void reusesSourceEvidenceAcrossOutputsAndRetainsItAfterReplacement() throws Exception {
        var firstBody = output("paper");
        String first = data(write("POST", "/10/outputs", ALICE, "first", firstBody), 201).path("id").asText();
        var secondBody = output("paper");
        secondBody.put("title", "第二项论文");
        data(write("POST", "/10/outputs", ALICE, "second", secondBody), 201);
        assertEquals(1, count("out_source_ref"));
        assertEquals(2, count("out_output_source"));
        data(write("PATCH", "/10/outputs/" + first, ALICE, "same-source", Map.of("version", 1,
                "sourceReferences", firstBody.get("sourceReferences"))), 200);
        data(write("PATCH", "/10/outputs/" + first, ALICE, "new-source", Map.of("version", 2,
                "sourceReferences", List.of("https://example.org/replacement"))), 200);
        assertEquals(2, count("out_source_ref"));
        assertEquals(2, count("out_output_source"));
        assertEquals(40901, error(write("DELETE", "/10/outputs/" + first + "?version=1", ALICE, "old-unlink", null), 409));
        assertEquals(3, number("SELECT version FROM out_output WHERE id=" + first));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE result='version_conflict'"));
    }

    @Test
    void replaysPortalVisibilityAndOutputUpdatesWithOriginalReceipts() throws Exception {
        var profileBody = Map.of("version", portalVersion(), "name", "幂等维护");
        var profile = data(write("PATCH", "/10", ALICE, "profile", profileBody), 200);
        assertEquals(profile, data(write("PATCH", "/10", ALICE, "profile", profileBody), 200));
        var visibilityBody = visibility(profile.path("version").asLong(), "restricted");
        var visible = data(write("PUT", "/10/visibility", ALICE, "visible", visibilityBody), 200);
        assertEquals(visible, data(write("PUT", "/10/visibility", ALICE, "visible", visibilityBody), 200));
        String id = data(write("POST", "/10/outputs", ALICE, "new", output("paper")), 201).path("id").asText();
        var outputBody = Map.of("version", 1, "title", "幂等成果");
        var updated = data(write("PATCH", "/10/outputs/" + id, ALICE, "updated", outputBody), 200);
        assertEquals(updated, data(write("PATCH", "/10/outputs/" + id, ALICE, "updated", outputBody), 200));
        assertEquals(4, count("sys_audit_log"));
        assertEquals(2, number("SELECT version FROM out_output WHERE id=" + id));
    }

    @Test
    void portalAndVisibilityShareOneOptimisticVersion() throws Exception {
        long version = portalVersion();
        var responses = race(
                () -> write("PATCH", "/10", ALICE, "profile-race", Map.of("version", version, "name", "并发更新")),
                () -> write("PUT", "/10/visibility", ALICE, "visibility-race", visibility(version, "restricted")));
        assertEquals(List.of(200, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
        assertTrue(portalVersion() > version);
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE result='success'"));
        assertEquals(1, number("SELECT COUNT(*) FROM sys_audit_log WHERE result='version_conflict'"));
    }

    @Test
    void auditAndReplayFailuresRollBackEachWriteAndAllowSameKeyRetry() throws Exception {
        String id = data(write("POST", "/10/outputs", ALICE, "setup", output("paper")), 201).path("id").asText();
        for (String failedTable : List.of("sys_audit_log", "clm_idempotency")) {
            for (String operation : List.of("profile", "visibility", "create", "update", "unlink")) {
                long version = portalVersion();
                long outputVersion = number("SELECT version FROM out_output WHERE id=" + id);
                long audits = count("sys_audit_log");
                long replays = count("clm_idempotency");
                long outputs = count("out_output");
                long authors = count("out_output_author");
                long sources = count("out_output_source");
                String oldName = scalar("SELECT display_name FROM sch_scholar WHERE id=10").toString();
                String oldVisibility = String.valueOf(scalar("SELECT portal_visibility FROM sch_scholar WHERE id=10"));
                String oldTitle = scalar("SELECT title FROM out_output WHERE id=" + id).toString();
                String key = failedTable + operation;
                String method = switch (operation) { case "create" -> "POST"; case "visibility" -> "PUT"; case "unlink" -> "DELETE"; default -> "PATCH"; };
                String path = switch (operation) { case "create" -> "/10/outputs"; case "update" -> "/10/outputs/" + id; case "unlink" -> "/10/outputs/" + id + "?version=" + outputVersion; case "visibility" -> "/10/visibility"; default -> "/10"; };
                Object body = switch (operation) {
                    case "create" -> output("patent");
                    case "update" -> Map.of("version", outputVersion, "title", key);
                    case "unlink" -> null;
                    case "visibility" -> visibility(version, "restricted");
                    default -> Map.of("version", version, "name", key);
                };
                execute("CREATE TRIGGER fixture_c205_failure BEFORE INSERT ON " + failedTable
                        + (MYSQL == null ? " FOR EACH ROW CALL 'com.asp.scholar.FailingWriteTrigger'"
                        : " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='C2-05 injected storage failure'"));
                try {
                    error(write(method, path, ALICE, key, body), 503);
                    assertEquals(version, portalVersion());
                    assertEquals(outputVersion, number("SELECT version FROM out_output WHERE id=" + id));
                    assertEquals(oldName, scalar("SELECT display_name FROM sch_scholar WHERE id=10"));
                    assertEquals(oldVisibility, String.valueOf(scalar("SELECT portal_visibility FROM sch_scholar WHERE id=10")));
                    assertEquals(oldTitle, scalar("SELECT title FROM out_output WHERE id=" + id));
                    assertEquals(audits, count("sys_audit_log"));
                    assertEquals(replays, count("clm_idempotency"));
                    assertEquals(outputs, count("out_output"));
                    assertEquals(authors, count("out_output_author"));
                    assertEquals(sources, count("out_output_source"));
                } finally {
                    execute("DROP TRIGGER fixture_c205_failure");
                }
                var receipt = data(write(method, path, ALICE, key, body), operation.equals("create") ? 201 : 200);
                assertEquals(receipt, data(write(method, path, ALICE, key, body), operation.equals("create") ? 201 : 200));
                if (operation.equals("unlink")) {
                    execute("INSERT INTO out_output_author(id,output_id,scholar_id) VALUES(" + (failedTable.equals("sys_audit_log") ? 8001 : 8002) + "," + id + ",10)");
                }
            }
        }
    }

    @Test
    void canonicalPayloadAndExpiryKeepIdempotencyScopedToActorOperationAndObject() throws Exception {
        var body = output("paper");
        var receipt = data(write("POST", "/10/outputs", ALICE, "canonical", body), 201);
        var reversed = new java.util.LinkedHashMap<String, Object>();
        body.keySet().stream().sorted(java.util.Comparator.reverseOrder()).forEach(key -> reversed.put(key, body.get(key)));
        assertEquals(receipt, data(write("POST", "/10/outputs", ALICE, "canonical", reversed), 201));
        data(write("PATCH", "/10", ALICE, "canonical", Map.of("version", portalVersion(), "name", "同键不同操作")), 200);
        var other = output("patent");
        data(write("POST", "/20/outputs", BOB, "canonical", other), 201);
        execute("UPDATE clm_idempotency SET expires_at='2020-01-01 00:00:00'");
        body.put("title", "过期后新的成果");
        var next = data(write("POST", "/10/outputs", ALICE, "canonical", body), 201);
        assertNotEquals(receipt.path("id"), next.path("id"));
        assertEquals(4, count("sys_audit_log"));
    }

    @Test
    void mysqlBusyKeysReturnRetryAfterForEveryWrite() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(MYSQL != null, "需要真实 MySQL 命名锁");
        var body = Map.of("version", portalVersion(), "name", "命名锁后重试");
        for (String operation : List.of("updateScholarPortal:10", "setPortalVisibility:10", "createOutput:10",
                "updateOutput:10:101", "unlinkScholarOutput:10:101")) {
            String scope = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("1|" + operation + "|busy").getBytes(StandardCharsets.UTF_8)));
            try (var connection = db(); var lock = connection.prepareStatement("SELECT GET_LOCK(?,0)")) {
                lock.setString(1, scope);
                lock.executeQuery().close();
                var response = switch (operation.split(":")[0]) {
                    case "updateScholarPortal" -> write("PATCH", "/10", ALICE, "busy", body);
                    case "setPortalVisibility" -> write("PUT", "/10/visibility", ALICE, "busy", visibility(portalVersion(), "restricted"));
                    case "createOutput" -> write("POST", "/10/outputs", ALICE, "busy", output("paper"));
                    case "updateOutput" -> write("PATCH", "/10/outputs/101", ALICE, "busy", Map.of("version", 1, "title", "busy"));
                    default -> write("DELETE", "/10/outputs/101?version=1", ALICE, "busy", null);
                };
                assertEquals(40906, error(response, 409));
                assertEquals("1", response.headers().firstValue("Retry-After").orElseThrow());
            }
        }
        assertEquals(0, count("sys_audit_log"));
        assertEquals(0, count("clm_idempotency"));
        data(write("PATCH", "/10", ALICE, "busy", body), 200);
    }

    @Test
    void completenessFiltersInvisibleCandidatesAndRefreshesSourceAndUnlinkFacts() throws Exception {
        execute("INSERT INTO out_output(id,output_type,title,date_precision,is_public,deleted,merged_into) VALUES"
                + "(104,'paper','已删除','unknown',TRUE,1,NULL),(105,'paper','已合并','unknown',TRUE,0,101)");
        execute("UPDATE clm_claim_request SET selected_output_ids='[102,103,104,105,102,\"bad\",\"18446744073709551616\"]' WHERE id=1001");
        var before = data(get("/api/v1/scholars/10/completeness", ALICE), 200).path("missingItems");
        assertEquals(1, java.util.stream.StreamSupport.stream(before.spliterator(), false)
                .filter(item -> item.path("kind").asText().equals("unlinkedOutput")).count());
        assertTrue(before.toString().contains("102"));
        assertFalse(before.toString().contains("104"));
        assertFalse(before.toString().contains("105"));
        data(write("PATCH", "/10/outputs/101", ALICE, "source", Map.of("version", 1,
                "sourceReferences", List.of("https://example.org/source"))), 200);
        assertFalse(data(get("/api/v1/scholars/10/completeness", ALICE), 200).toString().contains("missingSource"));
        data(write("DELETE", "/10/outputs/101?version=2", ALICE, "unlink", null), 200);
        assertFalse(data(get("/api/v1/scholars/10/completeness", ALICE), 200).toString().contains("101"));
        execute("UPDATE clm_portal_grant SET revoked_at=CURRENT_TIMESTAMP WHERE scholar_id=10");
        error(get("/api/v1/scholars/10/completeness", ALICE), 403);
        execute("UPDATE out_output SET merged_into=NULL WHERE id=105");
    }

    @Test
    void capturesLiveOperationResponsesForOpenApiValidation() throws Exception {
        var initial = data(get("/api/v1/scholars/10", ALICE), 200);
        var profile = write("PATCH", "/10", ALICE, "contract-profile",
                Map.of("version", initial.path("version").asLong(), "name", "契约验证姓名"));
        record("updateScholarPortal", profile);
        long profileVersion = JSON.readTree(profile.body()).path("data").path("version").asLong();

        var created = write("POST", "/10/outputs", ALICE, "contract-create", output("paper"));
        record("createOutput", created);
        String outputId = JSON.readTree(created.body()).path("data").path("id").asText();
        var updated = write("PATCH", "/10/outputs/" + outputId, ALICE, "contract-update",
                Map.of("version", 1, "title", "契约验证修改"));
        record("updateOutput", updated);
        record("updateOutput", write("PATCH", "/10/outputs/" + outputId, ALICE, "contract-stale",
                Map.of("version", 1, "title", "旧版本")));
        record("unlinkScholarOutput", write("DELETE", "/10/outputs/" + outputId + "?version=2",
                ALICE, "contract-unlink", null));

        record("setPortalVisibility", write("PUT", "/10/visibility", ALICE, "contract-visibility",
                visibility(profileVersion, "restricted")));
        record("getPortalCompleteness", get("/api/v1/scholars/10/completeness", ALICE));
        record("updateScholarPortal", write("PATCH", "/10", BOB, "contract-forbidden",
                Map.of("version", profileVersion + 1, "name", "未授权")));
    }

    @Test
    void richExtensionFieldsAndCommonTextPersistAcrossCreateAndUpdate() throws Exception {
        execute("INSERT INTO sch_institution(id,name,name_norm) VALUES(31,'测试机构','测试机构')");
        var detailsByType = List.of(
                JSON.readTree("{\"type\":\"paper\",\"doi\":\"10.1234/rich\",\"venue\":\"测试期刊\",\"citationCount\":7,\"keywords\":[\"专属关键词\"]}"),
                JSON.readTree("{\"type\":\"patent\",\"patentNumber\":\"CN-rich\",\"inventors\":[\"未建档发明人\",\"示例学者乙\"],\"applicants\":[\"申请人甲\",\"申请人乙\"],\"applicationDate\":{\"value\":\"2024-03-07\",\"precision\":\"day\"},\"grantDate\":{\"value\":\"2025-06\",\"precision\":\"month\"},\"legalStatus\":\"有效\"}"),
                JSON.readTree("{\"type\":\"project\",\"projectNumber\":\"P-rich\",\"principal\":\"未建档负责人\",\"institution\":{\"id\":\"31\",\"name\":\"测试机构\"},\"category\":\"基础研究\",\"startDate\":{\"value\":\"2024-01-01\",\"precision\":\"day\"},\"endDate\":{\"value\":\"2026-12-31\",\"precision\":\"day\"}}"),
                JSON.readTree("{\"type\":\"award\",\"awardName\":\"测试奖项\",\"level\":\"一等奖\",\"awardYear\":2023,\"recipients\":[\"获奖者乙\",\"获奖者甲\"],\"institution\":{\"id\":\"31\",\"name\":\"测试机构\"},\"relatedOutputIds\":[\"101\"]}"));
        for (var details : detailsByType) {
            String type = details.path("type").asText();
            var body = output(type);
            body.put("typeDetails", details);
            String id = data(write("POST", "/10/outputs", ALICE, "rich-" + type, body), 201).path("id").asText();
            long version = data(write("PATCH", "/10/outputs/" + id, ALICE, "title-" + type,
                    Map.of("version", 1, "title", "保留扩展")), 200).path("version").asLong();
            var table = "out_" + type;
            var stored = JSON.valueToTree(snapshot(table, id));
            switch (type) {
                case "paper" -> {
                    assertEquals("10.1234/rich", stored.path("doi").asText());
                    assertEquals(7, stored.path("citation_count").asInt());
                    assertEquals("测试摘要", stored.path("abstract").asText());
                }
                case "patent" -> {
                    assertEquals(details.path("inventors"), JSON.readTree(stored.path("inventor_names").asText()));
                    assertEquals(details.path("applicants"), JSON.readTree(stored.path("applicants").asText()));
                    assertEquals("2025-06", stored.path("grant_date_value").asText());
                    assertEquals("month", stored.path("grant_date_precision").asText());
                    assertTrue(stored.path("grant_date").isNull());
                    for (var date : List.of(new String[]{"2025", "year"}, new String[]{"2025-06", "month"},
                            new String[]{"2025-06-07", "day"}, new String[]{null, "unknown"})) {
                        var typeDetails = (com.fasterxml.jackson.databind.node.ObjectNode) details.deepCopy();
                        var grantDate = typeDetails.putObject("grantDate");
                        if (date[0] == null) grantDate.putNull("value"); else grantDate.put("value", date[0]);
                        grantDate.put("precision", date[1]);
                        version = data(write("PATCH", "/10/outputs/" + id, ALICE, "precision-" + date[1],
                                Map.of("version", version, "typeDetails", typeDetails)), 200).path("version").asLong();
                        assertEquals(date[0], scalar("SELECT grant_date_value FROM out_patent WHERE output_id=" + id));
                        assertEquals(date[1], scalar("SELECT grant_date_precision FROM out_patent WHERE output_id=" + id));
                    }
                }
                case "project" -> {
                    assertEquals("未建档负责人", stored.path("principal_name").asText());
                    assertTrue(stored.path("principal_id").isNull());
                    assertEquals(31, stored.path("institution_id").asInt());
                }
                case "award" -> {
                    assertEquals(2023, stored.path("award_year").asInt());
                    assertEquals(1, number("SELECT COUNT(*) FROM out_award_output WHERE award_id=" + id + " AND output_id=101"));
                    assertEquals("获奖者乙", scalar("SELECT recipient_name FROM out_award_recipient WHERE award_id=" + id + " ORDER BY recipient_order LIMIT 1"));
                }
            }
            if (!type.equals("paper")) {
                assertEquals("测试摘要", scalar("SELECT abstract_text FROM out_output WHERE id=" + id));
                assertEquals("[\"学术\"]", scalar("SELECT keywords FROM out_output WHERE id=" + id));
            } else {
                assertEquals("[\"学术\"]", scalar("SELECT keywords FROM out_paper WHERE output_id=" + id));
            }
            data(write("PATCH", "/10/outputs/" + id, ALICE, "clear-" + type,
                    JSON.readTree("{\"version\":" + version + ",\"abstract\":null,\"keywords\":[]}")), 200);
            assertNull(scalar("SELECT " + (type.equals("paper") ? "abstract FROM out_paper WHERE output_id=" : "abstract_text FROM out_output WHERE id=") + id));
            assertEquals(1, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + id + " AND scholar_id=10"));
            assertEquals(0, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + id + " AND scholar_id=20"));
        }
    }

    private static Map<String, Object> snapshot(String table, String id) throws Exception {
        try (var connection = db(); var query = connection.prepareStatement("SELECT * FROM " + table + " WHERE output_id=?")) {
            query.setBigDecimal(1, new java.math.BigDecimal(id));
            try (var row = query.executeQuery()) {
                assertTrue(row.next());
                var values = new java.util.LinkedHashMap<String, Object>();
                for (int column = 1; column <= row.getMetaData().getColumnCount(); column++) {
                    values.put(row.getMetaData().getColumnName(column).toLowerCase(java.util.Locale.ROOT), row.getString(column));
                }
                return values;
            }
        }
    }

    private static long portalVersion() throws Exception {
        return data(get("/api/v1/scholars/10", ALICE), 200).path("version").asLong();
    }

    private static JsonNode audit(String field) throws Exception {
        return JSON.readTree(scalar("SELECT " + field + " FROM sys_audit_log ORDER BY created_at DESC LIMIT 1").toString());
    }

    private static Map<String, Object> output(String type) {
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("type", type);
        body.put("title", "测试" + type);
        body.put("abstract", "测试摘要");
        body.put("keywords", List.of("学术"));
        body.put("relatedDate", Map.of("value", "2026", "precision", "year"));
        var details = JSON.createObjectNode().put("type", type);
        switch (type) {
            case "paper" -> { details.putNull("doi"); details.put("venue", "期刊"); }
            case "patent" -> details.put("patentNumber", "CN-test");
            case "project" -> details.put("projectNumber", "P-test");
            case "award" -> details.put("awardName", "测试奖");
        }
        body.put("typeDetails", details);
        body.put("sourceReferences", List.of("https://example.org/" + type));
        return body;
    }

    private static Map<String, Object> visibility(long version, String visibility) {
        return Map.of("version", version, "portalInformation", visibility, "claimEvidence", "authorized_only");
    }

    private static HttpResponse<byte[]> write(String method, String path, String user, String key, Object body) throws Exception {
        return request(method, "/api/v1/scholars" + path, user, key, "application/json",
                body == null ? null : JSON.writeValueAsBytes(body));
    }

    private static void record(String operationId, HttpResponse<byte[]> response) throws Exception {
        LIVE_CONTRACT_RESPONSES.add(Map.of("operationId", operationId, "status", response.statusCode(),
                "body", JSON.readTree(response.body())));
    }
}
