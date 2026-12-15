package com.asp.scholar.api;

import com.asp.commons.http.TraceFilter;
import com.asp.scholar.application.AppealService;
import com.asp.scholar.application.ClaimData.Actor;
import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ClaimRules.Status;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Locale;
import java.util.Map;

import static com.asp.scholar.domain.ClaimProblem.require;

/** 申诉的契约入口：提交、本人列表、审核队列与审核。 */
@RestController
@RequestMapping("/api/v1")
final class ClaimAppealController {
    private final AppealService service;
    private final Identity identity;

    ClaimAppealController(AppealService service, Identity identity) {
        this.service = service;
        this.identity = identity;
    }

    @PostMapping(path = "/claims/{id}/appeals", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Envelope> request(@PathVariable String id, @RequestBody JsonNode body,
                                     HttpServletRequest request) {
        var reply = service.request(actor(request), ClaimInputs.id(id), ClaimInputs.appeal(body), trace(request));
        var builder = ResponseEntity.status(reply.status()).cacheControl(CacheControl.noStore());
        if (reply.location() != null) {
            builder.location(URI.create(reply.location()));
        }
        return builder.body(new Envelope(0, "ok", reply.data(), trace(request)));
    }

    @GetMapping("/claim-appeals/mine")
    ResponseEntity<Envelope> mine(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  HttpServletRequest request) {
        require(page > 0 && size > 0, 40001, "page 和 size 须为正整数");
        return ok(service.mine(actor(request), page, Math.min(size, 100)), request);
    }

    @GetMapping("/admin/claim-appeals")
    ResponseEntity<Envelope> queue(@RequestParam(required = false) String status,
                                   @RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size,
                                   HttpServletRequest request) {
        require(page > 0 && size > 0, 40001, "page 和 size 须为正整数");
        return ok(service.queue(actor(request), status(status), page, Math.min(size, 100)), request);
    }

    @PostMapping(path = "/admin/claim-appeals/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Envelope> review(@PathVariable String id, @RequestBody JsonNode body,
                                    HttpServletRequest request) {
        var reply = service.review(actor(request), ClaimInputs.id(id), ClaimInputs.review(body), trace(request));
        return ok(reply.data(), request);
    }

    private Actor actor(HttpServletRequest request) {
        return identity.authenticate(request.getHeader(HttpHeaders.AUTHORIZATION));
    }

    private static Status status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Status.valueOf(value.trim().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new ClaimProblem(40001, "未知状态: " + value);
        }
    }

    private static String trace(HttpServletRequest request) {
        return TraceFilter.traceId(request);
    }

    private static ResponseEntity<Envelope> ok(Object data, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Envelope(0, "ok", data, trace(request)));
    }

    record Envelope(int code, String message, Object data, String traceId) {}
}