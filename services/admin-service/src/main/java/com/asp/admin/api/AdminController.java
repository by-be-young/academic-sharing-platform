package com.asp.admin.api;

import com.asp.admin.application.AdminService;
import com.asp.commons.web.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 管理端契约入口：采集任务、数据源、治理、审计与权限，路由权限由 AccessPolicy 统一判定。 */
@RestController
public class AdminController {
    private final AdminService admin;

    public AdminController(AdminService admin) {
        this.admin = admin;
    }

    public record CreateTask(String sourceCode) {}

    public record Action(String action) {}

    public record PreviewBody(String previewId) {}

    public record PermissionBody(String permission) {}

    private static String trace(HttpServletRequest request) {
        Object value = request.getAttribute("traceId");
        return value == null ? null : value.toString();
    }

    @PostMapping("/api/v1/admin/collection/tasks")
    ResponseEntity<ApiResponse.Success<Object>> createTask(
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestBody CreateTask body, HttpServletRequest request) {
        return ResponseEntity.accepted().body(ApiResponse.success(
            admin.createTask(idempotencyKey, body.sourceCode(), trace(request)), trace(request)));
    }

    @GetMapping("/api/v1/admin/collection/tasks")
    ApiResponse.Success<List<Object>> listTasks(HttpServletRequest request) {
        return ApiResponse.success(List.copyOf(admin.listTasks()), trace(request));
    }

    @GetMapping("/api/v1/admin/collection/tasks/{id}")
    ApiResponse.Success<Object> getTask(@PathVariable String id, HttpServletRequest request) {
        return ApiResponse.success(admin.getTask(id), trace(request));
    }

    @PostMapping("/api/v1/admin/collection/tasks/{id}/actions")
    ApiResponse.Success<Object> act(@PathVariable String id, @RequestBody Action body, HttpServletRequest request) {
        return ApiResponse.success(admin.actTask(id, body.action()), trace(request));
    }

    @GetMapping("/api/v1/admin/collection/sources")
    ApiResponse.Success<Object> listSources(HttpServletRequest request) {
        return ApiResponse.success(admin.listSources(), trace(request));
    }

    @PostMapping("/api/v1/admin/collection/sources/{id}/validate")
    ApiResponse.Success<Object> validateSource(@PathVariable String id, HttpServletRequest request) {
        return ApiResponse.success(admin.validateSource(id), trace(request));
    }

    @GetMapping("/api/v1/admin/governance")
    ApiResponse.Success<Object> listGovernance(HttpServletRequest request) {
        return ApiResponse.success(admin.listGovernance(), trace(request));
    }

    @PostMapping("/api/v1/admin/governance/{id}/preview")
    ApiResponse.Success<Object> preview(@PathVariable String id, HttpServletRequest request) {
        return ApiResponse.success(admin.previewGovernance(id), trace(request));
    }

    @PostMapping("/api/v1/admin/governance/{id}/execute")
    ApiResponse.Success<Object> execute(@PathVariable String id, @RequestBody PreviewBody body, HttpServletRequest request) {
        return ApiResponse.success(admin.executeGovernance(id, body.previewId()), trace(request));
    }

    @GetMapping("/api/v1/admin/audit")
    ApiResponse.Success<Object> audit(HttpServletRequest request) {
        return ApiResponse.success(admin.listAudit(), trace(request));
    }

    @PostMapping("/api/v1/admin/accounts/{id}/permissions/grant")
    ApiResponse.Success<Object> grant(@PathVariable String id, @RequestBody PermissionBody body,
        HttpServletRequest request) {
        return ApiResponse.success(admin.grant(id, body.permission()), trace(request));
    }

    @PostMapping("/api/v1/admin/accounts/{id}/permissions/revoke")
    ApiResponse.Success<Object> revoke(@PathVariable String id, @RequestBody PermissionBody body,
        HttpServletRequest request) {
        return ApiResponse.success(admin.revoke(id, body.permission()), trace(request));
    }

    /** 便于本地自检：返回服务已登记的治理项数量。 */
    @GetMapping("/api/v1/admin/governance/summary")
    ApiResponse.Success<Map<String, Integer>> summary(HttpServletRequest request) {
        return ApiResponse.success(Map.of("items", admin.listGovernance().size()), trace(request));
    }
}
