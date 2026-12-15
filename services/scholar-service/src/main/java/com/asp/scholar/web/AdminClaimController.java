package com.asp.scholar.web;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimReview;
import com.asp.scholar.claim.ClaimStatus;
import com.asp.scholar.claim.ClaimService;
import com.asp.scholar.claim.ClaimView;
import com.asp.scholar.log.Redactor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 人工审核（契约 reviewClaim）：自审拒绝、三项核对、资格原子授予。 */
@RestController
@RequestMapping("/api/v1/admin/claims")
public class AdminClaimController {

    private final ClaimService service;

    public AdminClaimController(ClaimService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> listForReview(
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        String traceId = ApiSupport.newTraceId();
        ClaimStatus filter = null;
        if (status != null && !status.isBlank()) {
            try {
                filter = ClaimStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest()
                        .body(ApiSupport.envelope(40001, "未知状态: " + status, null, traceId));
            }
        }
        List<ClaimView> items = service.listForReview(filter, page, size).stream()
                .map(ClaimView::of).toList();
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("items", items);
        data.put("total", service.countForReview(filter));
        data.put("page", page);
        data.put("size", Math.min(size, 100));
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", data, traceId));
    }

    @PostMapping("/{id}/review")
    public ResponseEntity<Map<String, Object>> review(
            HttpServletRequest request,
            @PathVariable("id") String id,
            @RequestBody ClaimReview review) {
        String traceId = ApiSupport.newTraceId();
        String reviewerAccountId = ApiSupport.accountId(request);
        Claim claim = service.review(id, reviewerAccountId, review);
        // 只记录标识与状态，不记录理由以外的个人信息
        String logLine = Redactor.claimEvent(claim.id(), review.approve() ? "approve" : "reject",
                claim.status().wireName());
        System.out.println(logLine);
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", ClaimView.of(claim), traceId));
    }
}
