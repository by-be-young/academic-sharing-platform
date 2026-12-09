package com.asp.scholar.web;

import com.asp.scholar.appeal.AppealService;
import com.asp.scholar.appeal.AppealStatus;
import com.asp.scholar.appeal.ClaimAppeal;
import com.asp.scholar.appeal.ClaimAppealView;
import com.asp.scholar.claim.ClaimReview;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 申诉审核队列与处理（契约 listClaimAppealsForReview / reviewClaimAppeal）。 */
@RestController
@RequestMapping("/api/v1/admin/claim-appeals")
public class AdminAppealController {

    private final AppealService service;

    public AdminAppealController(AppealService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        String traceId = ApiSupport.newTraceId();
        AppealStatus filter = null;
        if (status != null && !status.isBlank()) {
            try {
                filter = AppealStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest()
                        .body(ApiSupport.envelope(40001, "未知状态: " + status, null, traceId));
            }
        }
        List<ClaimAppealView> items = service.listForReview(filter, page, size).stream()
                .map(ClaimAppealView::of).toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("total", service.countForReview(filter));
        data.put("page", page);
        data.put("size", Math.min(size, 100));
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", data, traceId));
    }

    @PostMapping("/{id}/review")
    public ResponseEntity<Map<String, Object>> review(
            @RequestHeader("X-Account-Id") String reviewerAccountId,
            @PathVariable("id") String id,
            @RequestBody ClaimReview review) {
        String traceId = ApiSupport.newTraceId();
        ClaimAppeal appeal = service.review(id, reviewerAccountId, review);
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", ClaimAppealView.of(appeal), traceId));
    }
}
