package com.asp.scholar.web;

import com.asp.scholar.appeal.AppealService;
import com.asp.scholar.appeal.ClaimAppeal;
import com.asp.scholar.appeal.ClaimAppealRequest;
import com.asp.scholar.appeal.ClaimAppealView;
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

/** 申诉提交与查询（契约 requestClaimAppeal / listMyClaimAppeals）。 */
@RestController
public class AppealController {

    private final AppealService service;

    public AppealController(AppealService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/claims/{id}/appeals")
    public ResponseEntity<Map<String, Object>> request(
            @RequestHeader("X-Account-Id") String accountId,
            @PathVariable("id") String claimId,
            @RequestBody ClaimAppealRequest request) {
        String traceId = ApiSupport.newTraceId();
        ClaimAppeal appeal = service.request(accountId, claimId, request);
        return ResponseEntity.status(201)
                .body(ApiSupport.envelope(0, "ok", ClaimAppealView.of(appeal), traceId));
    }

    @GetMapping("/api/v1/claim-appeals/mine")
    public ResponseEntity<Map<String, Object>> mine(@RequestHeader("X-Account-Id") String accountId) {
        String traceId = ApiSupport.newTraceId();
        List<ClaimAppealView> items = service.mine(accountId).stream().map(ClaimAppealView::of).toList();
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", items, traceId));
    }
}
