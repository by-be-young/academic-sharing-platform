package com.asp.scholar.api;

import com.asp.commons.http.TraceFilter;
import com.asp.scholar.application.ClaimData.Actor;
import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.application.ClaimService;
import com.asp.scholar.domain.ClaimProblem;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.net.URI;
import static com.asp.scholar.domain.ClaimProblem.require;
import static com.asp.scholar.domain.ClaimRules.MAX_FILE_BYTES;

/** 认领申请、材料中转及审核的契约入口。 */
@RestController
@RequestMapping("/api/v1")
final class ClaimController {
    private static final String IDEMPOTENCY = "Idempotency-Key";
    private final ClaimService service;
    private final Identity identity;

    ClaimController(ClaimService service, Identity identity) {
        this.service = service;
        this.identity = identity;
    }

    @PostMapping(path = "/claim-evidence", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Envelope> upload(MultipartHttpServletRequest request) {
        Actor actor = actor(request);
        var files = request.getFiles("file");
        require(files.size() == 1 && request.getMultiFileMap().size() == 1, 40001, "请上传一份 file 材料");
        try (var content = files.getFirst().getInputStream()) {
            return reply(service.upload(actor, request.getHeader(IDEMPOTENCY),
                    content.readNBytes(MAX_FILE_BYTES + 1), trace(request)), request);
        } catch (IOException failure) {
            throw new ClaimProblem(40001, "无法读取上传材料");
        }
    }

    @GetMapping("/claim-evidence/{id}")
    ResponseEntity<byte[]> read(@PathVariable String id, HttpServletRequest request) {
        var download = service.download(actor(request), ClaimInputs.id(id));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(download.format().mediaType))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("evidence." + download.format().name()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(download.bytes());
    }

    @PostMapping(path = "/claims", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Envelope> submit(@RequestBody JsonNode body, HttpServletRequest request) {
        return reply(service.submit(actor(request), request.getHeader(IDEMPOTENCY),
                ClaimInputs.submit(body), trace(request)), request);
    }

    @PostMapping(path = "/claims/{id}/evidence", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Envelope> supplement(@PathVariable String id, @RequestBody JsonNode body,
                                        HttpServletRequest request) {
        return reply(service.supplement(actor(request), request.getHeader(IDEMPOTENCY), ClaimInputs.id(id),
                ClaimInputs.supplement(body), trace(request)), request);
    }

    @GetMapping("/claims/mine")
    ResponseEntity<Envelope> mine(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size, HttpServletRequest request) {
        return page(page, size, false, request);
    }

    @GetMapping("/claims/{id}")
    ResponseEntity<Envelope> detail(@PathVariable String id, HttpServletRequest request) {
        return ok(service.detail(actor(request), ClaimInputs.id(id), false), request);
    }

    @GetMapping("/admin/claims")
    ResponseEntity<Envelope> queue(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size, HttpServletRequest request) {
        return page(page, size, true, request);
    }

    @GetMapping("/admin/claims/{id}")
    ResponseEntity<Envelope> reviewDetail(@PathVariable String id, HttpServletRequest request) {
        return ok(service.detail(actor(request), ClaimInputs.id(id), true), request);
    }

    @PostMapping(path = "/admin/claims/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Envelope> review(@PathVariable String id, @RequestBody JsonNode body, HttpServletRequest request) {
        return ok(service.review(actor(request), ClaimInputs.id(id), ClaimInputs.review(body), trace(request)), request);
    }

    private Actor actor(HttpServletRequest request) {
        return identity.authenticate(request.getHeader(HttpHeaders.AUTHORIZATION));
    }

    private ResponseEntity<Envelope> page(int page, int size, boolean review, HttpServletRequest request) {
        Actor actor = actor(request);
        require(page > 0 && size > 0, 40001, "page 和 size 须为正整数");
        return ok(service.page(actor, review, page, Math.min(size, 100)), request);
    }

    private static String trace(HttpServletRequest request) {
        return TraceFilter.traceId(request);
    }

    private static ResponseEntity<Envelope> ok(Object data, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Envelope(0, "ok", data, trace(request)));
    }

    private static ResponseEntity<Envelope> reply(ClaimService.Reply reply, HttpServletRequest request) {
        var builder = ResponseEntity.status(reply.status()).cacheControl(CacheControl.noStore());
        if (reply.location() != null) {
            builder.location(URI.create(reply.location()));
        }
        return builder.body(new Envelope(0, "ok", reply.data(), trace(request)));
    }

    record Envelope(int code, String message, Object data, String traceId) {}
}
