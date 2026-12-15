package com.asp.scholar.api;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import com.asp.scholar.application.ScholarPortalService;
import com.asp.scholar.domain.ScholarPortal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 学者门户只读接口，契约 scholar.openapi.yaml 的 getScholarPortal。 */
@RestController
@RequestMapping("/api/v1/scholars")
public class ScholarPortalController {

    private final ScholarPortalService service;

    public ScholarPortalController(ScholarPortalService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse.Success<ScholarPortal>> portal(@PathVariable String id,
            HttpServletRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.read(id), HttpBaseline.traceId(request)));
    }
}
