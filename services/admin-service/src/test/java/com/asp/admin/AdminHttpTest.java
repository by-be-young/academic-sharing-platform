package com.asp.admin;

import com.asp.admin.api.*;
import com.asp.admin.infrastructure.IdentityClient;
import com.asp.commons.web.HttpBaseline;
import com.asp.admin.domain.Models.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import java.nio.file.*;
import java.util.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

/** HTTP 层使用真实业务/文件存储；认证服务替身仅返回冻结 getCurrentUser 契约。 */
class AdminHttpTest extends AdminTestBase {
    MockMvc mvc;
    MockRestServiceServer auth;
    @BeforeEach void http() {
        var builder = RestClient.builder().baseUrl("http://identity.invalid");
        auth = MockRestServiceServer.bindTo(builder).build();
        mvc = MockMvcBuilders.standaloneSetup(new AdminController(service,
                        new com.asp.admin.application.PermissionAdminService(
                                (actorId, accountId, permission, grant, reason, trace) ->
                                        new com.asp.admin.application.PermissionAdmin.Result(new PermissionReceipt(accountId, permission, grant), !grant, trace)),
                        new IdentityClient(builder.build())))
                .setControllerAdvice(new AdminErrors()).addFilters(HttpBaseline.filter())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
    }
    void identity(String account, List<String> permissions) throws Exception {
        auth.verify(); auth.reset();
        auth.expect(requestTo("http://identity.invalid/api/v1/auth/me")).andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("Authorization", "Bearer synthetic-token"))
                .andRespond(withSuccess(json.writeValueAsString(Map.of("code", 0, "message", "ok", "traceId", "auth-trace", "data",
                        Map.of("accountId", account, "username", "synthetic", "permissions", permissions))), MediaType.APPLICATION_JSON));
    }
    void adminIdentity() throws Exception { identity("admin", List.of("collection:manage", "data:govern")); }
    @Test void sourceValidationAndPermissionChangesUseContractMethods() throws Exception {
        identity("admin", List.of("collection:manage", "permission:configure"));
        mvc.perform(post("/api/v1/admin/collection/sources/synthetic-source/validate")
                        .header("Authorization", "Bearer synthetic-token").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configVersion\":\"cfg-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.eligible").value(true));
        identity("admin", List.of("permission:configure"));
        mvc.perform(post("/api/v1/admin/accounts/2/permissions/grant")
                        .header("Authorization", "Bearer synthetic-token").header("Idempotency-Key", "grant-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permission\":\"data:govern\",\"reason\":\"调整职责\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.granted").value(true))
                .andExpect(jsonPath("$.data.permission").value("data:govern"));
        identity("admin", List.of("permission:configure"));
        mvc.perform(post("/api/v1/admin/accounts/2/permissions/revoke")
                        .header("Authorization", "Bearer synthetic-token").header("Idempotency-Key", "revoke-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permission\":\"data:govern\",\"reason\":\"离岗\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.granted").value(false));
    }
    @Test void page07_09_10ResponsesAndErrors() throws Exception {
        adminIdentity();
        var created = mvc.perform(post("/api/v1/admin/collection/tasks").header("Authorization", "Bearer synthetic-token")
                        .header("Idempotency-Key", "create-key").header("X-Trace-Id", "trace-http").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(request())))
                .andExpect(status().isAccepted()).andExpect(header().string("Retry-After", "5"))
                .andExpect(jsonPath("$.data.status").value("PENDING")).andReturn();
        JsonNode page07 = json.readTree(created.getResponse().getContentAsByteArray());
        String taskId = page07.at("/data/id").asText();
        adminIdentity();
        mvc.perform(get("/api/v1/admin/collection/tasks/" + taskId).header("Authorization", "Bearer synthetic-token"))
                .andExpect(status().isOk()).andExpect(header().string("Retry-After", "5"));
        adminIdentity();
        var preview = mvc.perform(post("/api/v1/admin/governance/gov-1/preview").header("Authorization", "Bearer synthetic-token")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(change())))
                .andExpect(status().isOk()).andReturn();
        JsonNode page09 = json.readTree(preview.getResponse().getContentAsByteArray());
        String previewId = page09.at("/data/previewId").asText();
        adminIdentity();
        var execution = mvc.perform(post("/api/v1/admin/governance/gov-1/execute").header("Authorization", "Bearer synthetic-token")
                        .header("Idempotency-Key", "execution").header("X-Trace-Id", "trace-execute").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new Execute(previewId, 1))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(2)).andReturn();
        adminIdentity();
        var audit = mvc.perform(get("/api/v1/admin/audit").header("Authorization", "Bearer synthetic-token").param("traceId", "trace-execute"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.items[0].beforeValue.password").value("[REDACTED]"))
                .andReturn();
        Path output = Path.of("target/page-examples"); Files.createDirectories(output);
        Files.writeString(output.resolve("07-create.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(page07));
        Files.writeString(output.resolve("09-preview.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(page09));
        Files.writeString(output.resolve("09-execute.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(json.readTree(execution.getResponse().getContentAsByteArray())));
        Files.writeString(output.resolve("10-audit.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(json.readTree(audit.getResponse().getContentAsByteArray())));
        adminIdentity();
        mvc.perform(post("/api/v1/admin/governance/gov-1/execute").header("Authorization", "Bearer synthetic-token").header("Idempotency-Key", "new-key")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(new Execute(previewId, 1))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40901));
        auth.verify();
    }
    @Test void forgedHeadersMissingIdentityAndRevocationFailClosed() throws Exception {
        mvc.perform(get("/api/v1/admin/governance").header("X-Account-Id", "admin").header("X-Permissions", "data:govern"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));
        identity("admin", List.of());
        mvc.perform(get("/api/v1/admin/governance").header("Authorization", "Bearer synthetic-token"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        auth.verify(); auth.reset();
        auth.expect(requestTo("http://identity.invalid/api/v1/auth/me")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        mvc.perform(get("/api/v1/admin/collection/tasks").header("Authorization", "Bearer synthetic-token"))
                .andExpect(status().isUnauthorized());
        auth.verify(); auth.reset();
        auth.expect(requestTo("http://identity.invalid/api/v1/auth/me")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        mvc.perform(get("/api/v1/admin/collection/tasks").header("Authorization", "Bearer synthetic-token"))
                .andExpect(status().isServiceUnavailable());
        auth.verify();
    }
    @Test void creationPreviewAndAuditSuccessFailureAndForbidden() throws Exception {
        identity("outsider", List.of("collection:manage"));
        mvc.perform(post("/api/v1/admin/collection/tasks").header("Authorization", "Bearer synthetic-token").header("Idempotency-Key", "x")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(request()))).andExpect(status().isForbidden());
        adminIdentity(); available = false;
        mvc.perform(post("/api/v1/admin/collection/tasks").header("Authorization", "Bearer synthetic-token").header("Idempotency-Key", "x")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(request()))).andExpect(status().isServiceUnavailable());
        identity("outsider", List.of("data:govern"));
        mvc.perform(post("/api/v1/admin/governance/gov-1/preview").header("Authorization", "Bearer synthetic-token")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(change()))).andExpect(status().isForbidden());
        adminIdentity();
        mvc.perform(post("/api/v1/admin/governance/gov-1/preview").header("Authorization", "Bearer synthetic-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":99,\"action\":\"correct\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict());
        identity("admin", List.of("claim:review"));
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", "Bearer synthetic-token")).andExpect(status().isForbidden());
        adminIdentity();
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", "Bearer synthetic-token").param("from", "2026-12-07T00:00:00Z").param("to", "2026-12-06T00:00:00Z"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/audit").param("page", "invalid")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/governance/gov-1/execute").contentType(MediaType.APPLICATION_JSON).content("{\"previewId\":\"x\",\"version\":1,\"action\":\"merge\"}"))
                .andExpect(status().isBadRequest());
        auth.verify();
    }
}
