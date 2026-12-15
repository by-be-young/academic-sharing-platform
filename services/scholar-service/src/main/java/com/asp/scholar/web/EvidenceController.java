package com.asp.scholar.web;

import com.asp.scholar.evidence.Evidence;
import com.asp.scholar.evidence.EvidenceService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/** 材料上传（契约 uploadClaimEvidence）：只返回材料引用，不返回内容与公开地址。 */
@RestController
@RequestMapping("/api/v1/claim-evidence")
public class EvidenceController {

    private final EvidenceService evidence;

    public EvidenceController(EvidenceService evidence) {
        this.evidence = evidence;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> upload(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file) throws IOException {
        String traceId = ApiSupport.newTraceId();
        String accountId = ApiSupport.accountId(request);
        Evidence e = evidence.upload(accountId, file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.status(201).body(ApiSupport.envelope(0, "ok", e, traceId));
    }
}
