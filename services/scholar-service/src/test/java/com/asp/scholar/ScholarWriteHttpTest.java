package com.asp.scholar;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** C2-05 门户维护 HTTP 级验证：真实请求、事务、授权、版本、审计与完善度。 */
class ScholarWriteHttpTest extends ClaimHttpFixture {
    @BeforeEach
    void portalGrants() throws Exception {
        execute("""
                INSERT INTO clm_claim_request(id,account_id,scholar_id,status,submitted_at)
                VALUES (5011,1,10,'approved',CURRENT_TIMESTAMP(6)),(5012,2,20,'approved',CURRENT_TIMESTAMP(6))
                """);
        execute("""
                INSERT INTO clm_portal_grant(id,claim_id,account_id,scholar_id,granted_at)
                VALUES (6011,5011,1,10,CURRENT_TIMESTAMP(6)),(6012,5012,2,20,CURRENT_TIMESTAMP(6))
                """);
        execute("INSERT INTO sch_field(id,taxonomy_version,code,name,parent_id,depth) "
                + "VALUES (1,'v1','0812','计算机',NULL,1)");
        execute("INSERT INTO sch_institution(id,name,name_norm) VALUES (1,'测试大学','测试大学')");
        execute("INSERT INTO sch_scholar_institution(scholar_id,institution_id) VALUES (10,1)");
    }

    @Test
    void updatesPortalAndRecordsAuditWithNullSafeBeforeValue() throws Exception {
        long before = version(10);
        var body = JSON.createObjectNode().put("version", before).put("name", "新名称");
        body.putArray("researchFields").add("0812");

        var response = call("PATCH", "/api/v1/scholars/10", ALICE, "portal-1", body.toString());
        JsonNode data = data(response, 200);
        assertEquals("10", data.path("id").asText());
        long after = data.path("version").asLong();
        assertTrue(after > before, "门户版本必须严格推进");
        assertEquals("新名称", scalar("SELECT display_name FROM sch_scholar WHERE id=10"));
        assertEquals(1L, number("SELECT COUNT(*) FROM sch_scholar_field WHERE scholar_id=10 AND field_id=1"));

        JsonNode audit = audit("scholar.portal.update", "10");
        assertEquals(1, audit.path("actorId").asInt());
        assertTrue(audit.path("before").path("orcid").isNull());
        assertEquals("新名称", audit.path("after").path("name").asText());
        assertEquals("0812", audit.path("after").path("researchFields").get(0).asText());

        var withOrcid = JSON.createObjectNode().put("version", after).put("orcid", "0000-0002-1825-0097");
        JsonNode saved = data(call("PATCH", "/api/v1/scholars/10", ALICE,
                "portal-orcid-1", withOrcid.toString()), 200);
        assertEquals("0000-0002-1825-0097", scalar("SELECT orcid FROM sch_scholar WHERE id=10"));
        var clearOrcid = JSON.createObjectNode().put("version", saved.path("version").asLong()).putNull("orcid");
        data(call("PATCH", "/api/v1/scholars/10", ALICE, "portal-orcid-2", clearOrcid.toString()), 200);
        assertNull(scalar("SELECT orcid FROM sch_scholar WHERE id=10"));
    }

    @Test
    void rejectsStaleVersionAndNonOwnerWithoutWrites() throws Exception {
        long current = version(10);
        var body = JSON.createObjectNode().put("version", current).put("name", "第一次修改");
        data(call("PATCH", "/api/v1/scholars/10", ALICE, "portal-stale-1", body.toString()), 200);

        error(call("PATCH", "/api/v1/scholars/10", ALICE, "portal-stale-2", body.toString()), 409);
        assertEquals("第一次修改", scalar("SELECT display_name FROM sch_scholar WHERE id=10"));
        assertEquals(1L, number("SELECT COUNT(*) FROM sys_audit_log WHERE action='scholar.portal.update'"));

        long latest = version(10);
        var outsiderBody = JSON.createObjectNode().put("version", latest).put("name", "越权修改");
        error(call("PATCH", "/api/v1/scholars/10", BOB, "portal-outsider", outsiderBody.toString()), 403);
        assertEquals("第一次修改", scalar("SELECT display_name FROM sch_scholar WHERE id=10"));
        assertEquals(0L, number("SELECT COUNT(*) FROM sys_audit_log WHERE actor_id=2 AND action='scholar.portal.update'"));

        var noKey = JSON.createObjectNode().put("version", latest).put("name", "无幂等键");
        error(call("PATCH", "/api/v1/scholars/10", ALICE, null, noKey.toString()), 400);
    }

    @Test
    void storesTwoObjectVisibilityAsOneJsonValueAndAuditsBothSides() throws Exception {
        long current = version(10);
        var body = JSON.createObjectNode().put("version", current).put("portalInformation", "restricted")
                .put("claimEvidence", "authorized_only");
        JsonNode data = data(call("PUT", "/api/v1/scholars/10/visibility", ALICE, "vis-1", body.toString()), 200);
        assertTrue(data.path("version").asLong() > current);

        JsonNode visibility = JSON.readTree(scalar("SELECT portal_visibility FROM sch_scholar WHERE id=10").toString());
        assertEquals(2, visibility.size());
        assertEquals("restricted", visibility.path("portalInformation").asText());
        assertEquals("authorized_only", visibility.path("claimEvidence").asText());

        JsonNode audit = audit("scholar.visibility.update", "10");
        assertEquals("public", audit.path("before").path("portalInformation").asText());
        assertEquals("authorized_only", audit.path("before").path("claimEvidence").asText());
        assertEquals("restricted", audit.path("after").path("portalInformation").asText());

        long latest = version(10);
        var invalid = JSON.createObjectNode().put("version", latest).put("portalInformation", "public")
                .put("claimEvidence", "public");
        error(call("PUT", "/api/v1/scholars/10/visibility", ALICE, "vis-invalid", invalid.toString()), 400);
        var valid = JSON.createObjectNode().put("version", latest).put("portalInformation", "public")
                .put("claimEvidence", "authorized_only");
        error(call("PUT", "/api/v1/scholars/10/visibility", BOB, "vis-outsider", valid.toString()), 403);
    }

    @Test
    void createsOutputWritesFactsAuditAndReusesSourceReference() throws Exception {
        var body = paper("标题", "摘要", "https://example.org/portal/paper-1");
        var response = call("POST", "/api/v1/scholars/10/outputs", ALICE, "output-create-1", body.toString());
        JsonNode first = data(response, 201);
        String outputId = first.path("id").asText();
        assertEquals(1, first.path("version").asLong());
        assertEquals("/api/v1/outputs/" + outputId, response.headers().firstValue("Location").orElseThrow());

        assertEquals("paper", scalar("SELECT output_type FROM out_output WHERE id=" + outputId));
        assertEquals("标题", scalar("SELECT title FROM out_output WHERE id=" + outputId));
        assertEquals("摘要", scalar("SELECT abstract FROM out_paper WHERE output_id=" + outputId));
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + outputId));
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output_source WHERE output_id=" + outputId));
        assertEquals(1L, number("SELECT COUNT(*) FROM out_source_ref"));

        JsonNode audit = audit("output.create", outputId);
        assertEquals(1, audit.path("actorId").asInt());
        assertTrue(audit.path("before").isNull());
        assertEquals("标题", audit.path("after").path("title").asText());

        var second = paper("标题二", "摘要二", "https://example.org/portal/paper-1");
        data(call("POST", "/api/v1/scholars/10/outputs", ALICE, "output-create-2", second.toString()), 201);
        assertEquals(1L, number("SELECT COUNT(*) FROM out_source_ref"));
        assertEquals(2L, number("SELECT COUNT(*) FROM out_output_source"));

        error(call("POST", "/api/v1/scholars/10/outputs", BOB, "output-outsider", body.toString()), 403);
        assertEquals(2L, number("SELECT COUNT(*) FROM out_output WHERE title LIKE '标题%'"));
    }

    @Test
    void updatesPaperWithoutErasingUnspecifiedFieldsAndRejectsStaleVersion() throws Exception {
        String outputId = createOutput("更新前", "保留摘要", "https://example.org/portal/update-1");
        long current = 1;
        ObjectNode update = JSON.createObjectNode().put("version", current);
        ObjectNode details = update.putObject("typeDetails");
        details.put("type", "paper").put("doi", "10.1000/example").put("venue", "测试会议");
        JsonNode updated = data(call("PATCH", "/api/v1/scholars/10/outputs/" + outputId, ALICE,
                "output-update-1", update.toString()), 200);
        long next = updated.path("version").asLong();
        assertTrue(next > current);
        assertEquals("保留摘要", scalar("SELECT abstract FROM out_paper WHERE output_id=" + outputId));
        assertEquals("10.1000/example", scalar("SELECT doi FROM out_paper WHERE output_id=" + outputId));
        assertEquals("更新前", scalar("SELECT title FROM out_output WHERE id=" + outputId));

        var stale = JSON.createObjectNode().put("version", current).put("title", "旧版本覆盖");
        error(call("PATCH", "/api/v1/scholars/10/outputs/" + outputId, ALICE,
                "output-update-stale", stale.toString()), 409);
        assertEquals("更新前", scalar("SELECT title FROM out_output WHERE id=" + outputId));

        var clearAbstract = JSON.createObjectNode().put("version", next).putNull("abstract");
        JsonNode cleared = data(call("PATCH", "/api/v1/scholars/10/outputs/" + outputId, ALICE,
                "output-update-clear", clearAbstract.toString()), 200);
        assertTrue(cleared.path("version").asLong() > next);
        assertNull(scalar("SELECT abstract FROM out_paper WHERE output_id=" + outputId));

        var outsider = JSON.createObjectNode().put("version", cleared.path("version").asLong()).put("title", "越权");
        error(call("PATCH", "/api/v1/scholars/10/outputs/" + outputId, BOB,
                "output-update-outsider", outsider.toString()), 403);
        var otherOutput = JSON.createObjectNode().put("version", 1).put("title", "越权修改他人成果");
        error(call("PATCH", "/api/v1/scholars/10/outputs/102", ALICE,
                "output-update-other", otherOutput.toString()), 403);
    }

    @Test
    void unlinksOnlyScholarRelationAndKeepsOutputFact() throws Exception {
        String outputId = createOutput("解除关联", "摘要", "https://example.org/portal/unlink-1");
        error(call("DELETE", "/api/v1/scholars/10/outputs/" + outputId, ALICE,
                "output-unlink-missing-version", null), 400);
        error(call("DELETE", "/api/v1/scholars/10/outputs/" + outputId + "?version=999", ALICE,
                "output-unlink-stale", null), 409);
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + outputId));

        JsonNode data = data(call("DELETE", "/api/v1/scholars/10/outputs/" + outputId + "?version=1", ALICE,
                "output-unlink-1", null), 200);
        assertEquals(2, data.path("version").asLong());
        assertEquals(0L, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + outputId));
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output WHERE id=" + outputId));
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output_source WHERE output_id=" + outputId));
        JsonNode audit = audit("output.unlink", outputId);
        assertTrue(audit.path("before").path("linked").asBoolean());
        assertFalse(audit.path("after").path("linked").asBoolean());

        error(call("DELETE", "/api/v1/scholars/10/outputs/102?version=1", ALICE,
                "output-unlink-other", null), 403);
    }

    @Test
    void replaysSameIdempotencyKeyAndRejectsDifferentPayload() throws Exception {
        var createBody = paper("幂等成果", "摘要", "https://example.org/portal/idempotent-1");
        JsonNode created = data(call("POST", "/api/v1/scholars/10/outputs", ALICE,
                "idem-create-1", createBody.toString()), 201);
        JsonNode replayed = data(call("POST", "/api/v1/scholars/10/outputs", ALICE,
                "idem-create-1", createBody.toString()), 201);
        assertEquals(created.path("id").asText(), replayed.path("id").asText());
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output WHERE title='幂等成果'"));

        var changedCreate = paper("幂等成果改", "摘要", "https://example.org/portal/idempotent-1");
        assertEquals(40902, error(call("POST", "/api/v1/scholars/10/outputs", ALICE,
                "idem-create-1", changedCreate.toString()), 409));
        assertEquals(1L, number("SELECT COUNT(*) FROM out_output WHERE title LIKE '幂等成果%'"));

        long current = version(10);
        var portal = JSON.createObjectNode().put("version", current).put("name", "幂等门户");
        JsonNode updated = data(call("PATCH", "/api/v1/scholars/10", ALICE, "idem-portal-1", portal.toString()), 200);
        JsonNode portalReplay = data(call("PATCH", "/api/v1/scholars/10", ALICE, "idem-portal-1", portal.toString()), 200);
        assertEquals(updated.path("version").asLong(), portalReplay.path("version").asLong());
        var changedPortal = JSON.createObjectNode().put("version", current).put("name", "幂等门户改");
        assertEquals(40902, error(call("PATCH", "/api/v1/scholars/10", ALICE,
                "idem-portal-1", changedPortal.toString()), 409));
        assertEquals("幂等门户", scalar("SELECT display_name FROM sch_scholar WHERE id=10"));

        String outputId = createOutput("幂等解除", "摘要", "https://example.org/portal/idempotent-2");
        JsonNode unlinked = data(call("DELETE", "/api/v1/scholars/10/outputs/" + outputId + "?version=1",
                ALICE, "idem-unlink-1", null), 200);
        JsonNode unlinkReplay = data(call("DELETE", "/api/v1/scholars/10/outputs/" + outputId + "?version=1",
                ALICE, "idem-unlink-1", null), 200);
        assertEquals(unlinked.path("version").asLong(), unlinkReplay.path("version").asLong());
        assertEquals(0L, number("SELECT COUNT(*) FROM out_output_author WHERE output_id=" + outputId));
    }

    @Test
    void completenessIsOwnerOnlyAndReturnsOnlyMissingItems() throws Exception {
        error(get("/api/v1/scholars/10/completeness", null), 401);
        error(get("/api/v1/scholars/10/completeness", BOB), 403);

        JsonNode data = data(get("/api/v1/scholars/10/completeness", ALICE), 200);
        assertEquals(1, data.size(), "完善度响应只能包含缺失项列表");
        assertTrue(data.path("missingItems").isArray());
        boolean sawOrcid = false;
        for (JsonNode item : data.path("missingItems")) {
            assertEquals(3, item.size());
            assertTrue(item.has("kind") && item.has("field") && item.has("targetId"));
            assertFalse(item.has("score") || item.has("ranking"));
            sawOrcid |= "orcid".equals(item.path("field").asText());
        }
        assertTrue(sawOrcid);
        assertFalse(data.path("missingItems").toString().contains("score"));
    }

    private static String createOutput(String title, String abstractText, String source) throws Exception {
        var response = call("POST", "/api/v1/scholars/10/outputs", ALICE,
                "create-" + Integer.toHexString(title.hashCode()), paper(title, abstractText, source).toString());
        return data(response, 201).path("id").asText();
    }

    private static ObjectNode paper(String title, String abstractText, String source) {
        ObjectNode body = JSON.createObjectNode();
        body.put("type", "paper").put("title", title).put("abstract", abstractText);
        body.putArray("keywords").add("测试关键词");
        body.putObject("relatedDate").put("value", "2025").put("precision", "year");
        ObjectNode details = body.putObject("typeDetails");
        details.put("type", "paper");
        details.putNull("doi");
        details.putNull("venue");
        body.putArray("sourceReferences").add(source);
        return body;
    }

    private static HttpResponse<byte[]> call(String method, String path, String user, String key, String json)
            throws Exception {
        return request(method, path, user, key, json == null ? null : "application/json",
                json == null ? null : json.getBytes(StandardCharsets.UTF_8));
    }

    private static long version(long scholarId) throws Exception {
        try (Connection connection = db();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT updated_at FROM sch_scholar WHERE id=?")) {
            statement.setLong(1, scholarId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next());
                Timestamp timestamp = row.getTimestamp(1);
                return timestamp.toInstant().getEpochSecond() * 1_000_000 + timestamp.toInstant().getNano() / 1_000;
            }
        }
    }

    private static JsonNode audit(String action, String objectId) throws Exception {
        try (Connection connection = db();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT actor_id, before_value, after_value FROM sys_audit_log
                      WHERE action=? AND object_id=? ORDER BY id DESC LIMIT 1
                     """)) {
            statement.setString(1, action);
            statement.setString(2, objectId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "未找到审计记录 " + action + "/" + objectId);
                var result = JSON.createObjectNode();
                result.put("actorId", row.getLong("actor_id"));
                String before = row.getString("before_value");
                String after = row.getString("after_value");
                result.set("before", before == null ? JSON.nullNode() : JSON.readTree(before));
                result.set("after", after == null ? JSON.nullNode() : JSON.readTree(after));
                return result;
            }
        }
    }
}
