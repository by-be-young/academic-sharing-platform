package com.asp.admin.api;

import com.asp.admin.application.AdminService;
import com.asp.admin.application.PermissionAdminService;
import com.asp.admin.domain.Models.*;
import com.asp.admin.infrastructure.IdentityClient;
import com.asp.commons.http.TraceFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.net.URI;
import java.util.Map;

/** 页面 07/09/10 的冻结 HTTP 操作；身份统一从认证服务取得。 */
@RestController
@RequestMapping("/api/v1/admin")
public final class AdminController {
    private final AdminService service;
    private final PermissionAdminService permissions;
    private final IdentityClient identity;
    public AdminController(AdminService service, PermissionAdminService permissions, IdentityClient identity) {
        this.service = service; this.permissions = permissions; this.identity = identity;
    }
    private Actor actor(HttpServletRequest r) { return identity.authenticate(r.getHeader("Authorization")); }
    private String trace(HttpServletRequest r) { return TraceFilter.traceId(r); }
    private ResponseEntity<?> ok(Object data, String trace) {
        return ResponseEntity.ok().header("X-Trace-Id", trace).body(Map.of("code", 0, "message", "ok", "traceId", trace, "data", data));
    }
    private ResponseEntity<?> accepted(Reply<Task> reply) {
        return ResponseEntity.accepted().location(URI.create(reply.data().statusUrl())).header("Retry-After", "5")
                .header("X-Trace-Id", reply.traceId()).body(Map.of("code", 0, "message", "ok", "traceId", reply.traceId(), "data", reply.data()));
    }
    @PostMapping("/collection/tasks")
    public ResponseEntity<?> create(@RequestBody TaskRequest request, @RequestHeader("Idempotency-Key") String key, HttpServletRequest r) {
        return accepted(service.create(actor(r), request, key, trace(r)));
    }
    @GetMapping("/collection/tasks")
    public ResponseEntity<?> tasks(@RequestParam(required = false) String status, @RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size, HttpServletRequest r) {
        return ok(service.tasks(actor(r), status, page, size), trace(r));
    }
    @GetMapping("/collection/tasks/{id}")
    public ResponseEntity<?> task(@PathVariable String id, HttpServletRequest r) {
        var task = service.getTask(actor(r), id);
        var response = ResponseEntity.ok();
        if (task.status() == Status.PENDING || task.status() == Status.RUNNING || task.status() == Status.RETRYING) response.header("Retry-After", "5");
        return response.body(Map.of("code", 0, "message", "ok", "traceId", trace(r), "data", task));
    }
    @PostMapping("/collection/tasks/{id}/actions")
    public ResponseEntity<?> action(@PathVariable String id, @RequestBody TaskAction request,
                                    @RequestHeader("Idempotency-Key") String key, HttpServletRequest r) {
        return accepted(service.action(actor(r), id, request, key, trace(r)));
    }
    @GetMapping("/collection/sources")
    public ResponseEntity<?> sources(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size, HttpServletRequest r) {
        return ok(service.sources(actor(r), page, size), trace(r));
    }
    @PostMapping("/collection/sources/{id}/validate")
    public ResponseEntity<?> validate(@PathVariable String id, @RequestBody ValidateRequest request, HttpServletRequest r) {
        return ok(service.validateSource(actor(r), id, request.configVersion()), trace(r));
    }
    @PostMapping("/accounts/{id}/permissions/grant")
    public ResponseEntity<?> grant(@PathVariable String id, @RequestBody PermissionChange request,
                                   @RequestHeader("Idempotency-Key") String key, HttpServletRequest r) {
        var reply = service.permission(actor(r), id, request, true, key, trace(r), permissions);
        return ok(reply.data(), reply.traceId());
    }
    @PostMapping("/accounts/{id}/permissions/revoke")
    public ResponseEntity<?> revoke(@PathVariable String id, @RequestBody PermissionChange request,
                                    @RequestHeader("Idempotency-Key") String key, HttpServletRequest r) {
        var reply = service.permission(actor(r), id, request, false, key, trace(r), permissions);
        return ok(reply.data(), reply.traceId());
    }
    @GetMapping("/governance")
    public ResponseEntity<?> items(@RequestParam(required = false) String status, @RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size, HttpServletRequest r) {
        return ok(service.items(actor(r), status, page, size), trace(r));
    }
    @PostMapping("/governance/{id}/preview")
    public ResponseEntity<?> preview(@PathVariable String id, @RequestBody Change change, HttpServletRequest r) {
        var reply = service.preview(actor(r), id, change, trace(r)); return ok(reply.data(), reply.traceId());
    }
    @PostMapping("/governance/{id}/execute")
    public ResponseEntity<?> execute(@PathVariable String id, @RequestBody Execute execute, @RequestHeader("Idempotency-Key") String key, HttpServletRequest r) {
        var reply = service.execute(actor(r), id, execute, key, trace(r)); return ok(reply.data(), reply.traceId());
    }
    @GetMapping("/audit")
    public ResponseEntity<?> audit(@RequestParam(required = false) String traceId, @RequestParam(required = false) String actorId,
                                   @RequestParam(required = false) String objectType, @RequestParam(required = false) String objectId,
                                   @RequestParam(required = false) String result, @RequestParam(required = false) Instant from,
                                   @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size, HttpServletRequest r) {
        return ok(service.audits(actor(r), new AuditFilter(traceId, actorId, objectType, objectId, result, from, to), page, size), trace(r));
    }
}
