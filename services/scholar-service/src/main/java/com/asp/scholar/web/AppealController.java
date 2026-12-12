package com.asp.scholar.web;

import com.asp.scholar.appeal.AppealService;
import com.asp.scholar.appeal.ClaimAppealRequest;
import com.asp.scholar.appeal.ClaimAppealView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
            HttpServletRequest httpRequest,
            @PathVariable("id") String claimId,
            @RequestBody ClaimAppealRequest appealRequest) {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(httpRequest);
        ClaimAppealView view = service.request(accountId, claimId, appealRequest);
        return ResponseEntity.status(201).body(ApiSupport.envelope(0, "ok", view, traceId));
    }

    @GetMapping("/api/v1/claim-appeals/mine")
    public ResponseEntity<Map<String, Object>> mine(HttpServletRequest request) {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(request);
        List<ClaimAppealView> items = service.mine(accountId);
        return ResponseEntity.ok(ApiSupport.envelope(0, "ok", items, traceId));
    }
}
