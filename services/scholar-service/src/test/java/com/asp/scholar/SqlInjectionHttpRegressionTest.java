package com.asp.scholar;

import static org.junit.jupiter.api.Assertions.*;

import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** HTTP 注入回归：经真实 scholar-service 端口写入恶意字符串，验证按字面值存储且库结构不变。 */
class SqlInjectionHttpRegressionTest extends ClaimHttpFixture {
    @BeforeEach
    void seed() throws Exception {
        execute("INSERT INTO sch_field(id,code,name,taxonomy_version,depth) VALUES(1,'0812','计算机','v1',1)");
        execute("INSERT INTO clm_claim_request(id,account_id,scholar_id,status,queue_state,submitted_at) VALUES"
                + "(1001,1,10,'approved','normal',CURRENT_TIMESTAMP),(1002,2,20,'approved','normal',CURRENT_TIMESTAMP)");
        execute("INSERT INTO clm_portal_grant(id,claim_id,account_id,scholar_id,granted_at) VALUES"
                + "(1001,1001,1,10,CURRENT_TIMESTAMP),(1002,1002,2,20,CURRENT_TIMESTAMP)");
    }

    @Test
    void maliciousStringsStoredLiterallyAndMaliciousPathIdsRejected() throws Exception {
        String namePayload = "李四'); DROP TABLE sch_scholar; --";
        var updated = data(write("PATCH", "/10", ALICE, "sqli-profile",
                Map.of("version", portalVersion(), "name", namePayload)), 200);
        assertTrue(updated.path("version").asLong() > 0);
        assertEquals(namePayload, String.valueOf(scalar("SELECT display_name FROM sch_scholar WHERE id=10")));
        assertEquals(2, count("sch_scholar"));

        String titlePayload = "论文'); DELETE FROM sys_user; --";
        String abstractPayload = "摘要' OR '1'='1";
        String sourcePayload = "https://example.org/?q=%27%20OR%201%3D1%20--";
        var body = new LinkedHashMap<String, Object>();
        body.put("type", "paper");
        body.put("title", titlePayload);
        body.put("abstract", abstractPayload);
        body.put("keywords", List.of("学术' OR '1'='1"));
        body.put("relatedDate", Map.of("value", "2026", "precision", "year"));
        var details = JSON.createObjectNode().put("type", "paper");
        details.putNull("doi");
        details.put("venue", "期刊'); DROP TABLE out_output; --");
        body.put("typeDetails", details);
        body.put("sourceReferences", List.of(sourcePayload));
        var created = data(write("POST", "/10/outputs", ALICE, "sqli-output", body), 201);
        String id = created.path("id").asText();
        var badBody = new LinkedHashMap<>(body);
        badBody.put("sourceReferences", List.of("https://example.org/?q=' OR 1=1 --"));
        error(write("POST", "/10/outputs", ALICE, "sqli-source", badBody), 400);

        assertEquals(titlePayload, String.valueOf(scalar("SELECT title FROM out_output WHERE id=" + id)));
        Object storedAbstract = scalar("SELECT abstract FROM out_paper WHERE output_id=" + id);
        assertEquals(abstractPayload, storedAbstract == null ? null : String.valueOf(storedAbstract));
        assertEquals(3, count("sys_user"));
        assertEquals(4, count("out_output"));
        data(get("/api/v1/scholars/10", ALICE), 200);

        error(write("PATCH", "/10/outputs/101%27%20OR%20%271%27%3D%271", ALICE, "sqli-id",
                Map.of("version", 1, "title", "x")), 404);
        error(get("/api/v1/scholars/10%27%20OR%20%271%27%3D%271", ALICE), 404);
        error(get("/api/v1/scholars/10%3BDROP%20TABLE%20sch_scholar", ALICE), 404);
        assertEquals(2, count("sch_scholar"));
    }

    private static long portalVersion() throws Exception {
        return data(get("/api/v1/scholars/10", ALICE), 200).path("version").asLong();
    }

    private static HttpResponse<byte[]> write(String method, String path, String user, String key, Object body) throws Exception {
        return request(method, "/api/v1/scholars" + path, user, key, "application/json",
                body == null ? null : JSON.writeValueAsBytes(body));
    }
}