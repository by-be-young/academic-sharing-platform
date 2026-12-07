package com.asp.output.api;

import com.asp.commons.security.Identity;
import com.asp.commons.security.IdentityFilter;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import com.asp.output.application.OutputReadService;
import com.asp.output.domain.OutputDetail;
import com.asp.output.domain.RelatedResults;
import com.asp.output.domain.SourceCompleteness;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 成果只读接口，契约 output.openapi.yaml 的 getOutput、related、source-completeness。 */
@RestController
@RequestMapping("/api/v1/outputs")
public class OutputController {

    private final OutputReadService service;

    public OutputController(OutputReadService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse.Success<OutputDetail>> detail(@PathVariable String id,
            HttpServletRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
            service.detail(id, identity(request)), HttpBaseline.traceId(request)));
    }

    @GetMapping("/{id}/related")
    public ResponseEntity<ApiResponse.Success<RelatedResults>> related(@PathVariable String id,
            HttpServletRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
            service.related(id, identity(request)), HttpBaseline.traceId(request)));
    }

    @GetMapping("/{id}/source-completeness")
    public ResponseEntity<ApiResponse.Success<SourceCompleteness>> sourceCompleteness(
            @PathVariable String id, HttpServletRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
            service.sourceCompleteness(id, identity(request)), HttpBaseline.traceId(request)));
    }

    /** 身份由 commons 过滤器校验后放入请求属性；匿名读为 null。 */
    private static Identity identity(HttpServletRequest request) {
        Object value = request.getAttribute(IdentityFilter.IDENTITY);
        return value instanceof Identity identity ? identity : null;
    }
}
