package com.asp.scholar.web;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimView;
import jakarta.servlet.http.HttpServletRequest;
import com.asp.scholar.claim.ClaimRequest;
import com.asp.scholar.claim.ClaimService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 认领申请（契约 scholar.openapi.yaml）。
 *
 * <p>身份从服务端验证后的请求属性读取，不接受客户端自报的主体标识。
 */
@RestController
@RequestMapping("/api/v1/claims")
public class ClaimController {

    private final ClaimService service;

    public ClaimController(ClaimService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> submit(
            HttpServletRequest httpRequest,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody ClaimRequest claimRequest) {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(httpRequest);
        ClaimService.Submission result = service.submit(accountId, idempotencyKey, claimRequest);
        Map<String, Object> body = ApiSupport.envelope(0, "ok", ClaimView.of(result.claim()), traceId);
        return result.created()
                ? ResponseEntity.status(201).body(body)
                : ResponseEntity.ok(body);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> get(
            HttpServletRequest request,
            @PathVariable("id") String id) {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(request);
        Claim claim = service.require(id);
        if (!claim.applicantAccountId().equals(accountId)) {
            return ResponseEntity.status(403)
                    .body(ApiSupport.envelope(40301, "无权查看该申请", null, traceId));
        }
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", ClaimView.of(claim), traceId));
    }

    @GetMapping("/mine")
    public ResponseEntity<Map<String, Object>> mine(HttpServletRequest request) {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(request);
        List<Claim> mine = service.ofApplicant(accountId);
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", mine.stream().map(ClaimView::of).toList(), traceId));
    }

    @PostMapping("/{id}/evidence")
    public ResponseEntity<Map<String, Object>> supplement(
            HttpServletRequest request,
            @PathVariable("id") String id,
            @RequestBody Map<String, List<String>> body) {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(request);
        Claim claim = service.supplement(accountId, id, body.getOrDefault("evidenceIds", List.of()));
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", ClaimView.of(claim), traceId));
    }
}
