package com.asp.scholar.web;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimReview;
import com.asp.scholar.claim.ClaimService;
import com.asp.scholar.claim.ClaimView;
import com.asp.scholar.log.Redactor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 人工审核（契约 reviewClaim）：自审拒绝、三项核对、资格原子授予。 */
@RestController
@RequestMapping("/api/v1/admin/claims")
public class AdminClaimController {

    private final ClaimService service;

    public AdminClaimController(ClaimService service) {
        this.service = service;
    }

    @PostMapping("/{id}/review")
    public ResponseEntity<Map<String, Object>> review(
            @RequestHeader("X-Account-Id") String reviewerAccountId,
            @PathVariable("id") String id,
            @RequestBody ClaimReview review) {
        String traceId = ApiSupport.newTraceId();
        Claim claim = service.review(id, reviewerAccountId, review);
        // 只记录标识与状态，不记录理由以外的个人信息
        String logLine = Redactor.claimEvent(claim.id(), review.approve() ? "approve" : "reject",
                claim.status().wireName());
        System.out.println(logLine);
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", ClaimView.of(claim), traceId));
    }
}
