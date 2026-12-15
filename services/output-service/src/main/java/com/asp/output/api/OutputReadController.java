package com.asp.output.api;

import static com.asp.output.domain.OutputRead.*;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.output.application.ReadOutputs;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 提供成果主详情及可独立加载、失败后单独重试的附加接口。 */
@RestController
@RequestMapping("/api/v1/outputs/{id}")
public class OutputReadController {
    private static final Logger LOG = LoggerFactory.getLogger(OutputReadController.class);
    private final ReadOutputs read;

    public OutputReadController(ReadOutputs read) {
        this.read = read;
    }

    @GetMapping
    ResponseEntity<Success> detail(@PathVariable String id, HttpServletRequest request) {
        var found = read.detail(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Resource-Version", found.version())
                .body(success(new DetailBody(found.detail()), request));
    }

    @GetMapping("/related")
    ResponseEntity<Success> related(@PathVariable String id, HttpServletRequest request) {
        return ok(read.related(id), request);
    }

    @GetMapping("/supplement")
    ResponseEntity<Success> supplement(@PathVariable String id, HttpServletRequest request) {
        return ok(read.supplement(id), request);
    }

    @GetMapping("/source-completeness")
    ResponseEntity<Success> completeness(@PathVariable String id, HttpServletRequest request) {
        return ok(read.completeness(id), request);
    }

    private static ResponseEntity<Success> ok(Object data, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(success(data, request));
    }

    private static Success success(Object data, HttpServletRequest request) {
        return new Success(0, "ok", data, TraceFilter.traceId(request));
    }

    @ExceptionHandler({Missing.class, Forbidden.class, Unavailable.class})
    ResponseEntity<ApiResponse.Error> failure(RuntimeException reason, HttpServletRequest request) {
        String traceId = TraceFilter.traceId(request);
        if (reason instanceof Unavailable) {
            LOG.warn("成果读取不可用 traceId={}", traceId, reason);
        }
        HttpStatus status = switch (reason) {
            case Missing ignored -> HttpStatus.NOT_FOUND;
            case Forbidden ignored -> HttpStatus.FORBIDDEN;
            default -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(ApiResponse.fromStatus(status, traceId));
    }

    record Success(int code, String message, Object data, String traceId) {}

    /** Java 关键字 abstract 在传输层仍按冻结契约命名。 */
    record DetailBody(Summary summary, @JsonProperty("abstract") String abstractText, java.util.List<Source> sources,
                      Object typeDetails, java.util.List<Authorship> authorships, java.util.List<Institution> institutions,
                      java.util.List<String> fields, java.util.List<String> keywords, java.util.List<Summary> relatedOutputs) {
        DetailBody(Detail detail) {
            this(detail.summary(), detail.abstractText(), detail.sources(), detail.typeDetails(), detail.authorships(),
                    detail.institutions(), detail.fields(), detail.keywords(), detail.relatedOutputs());
        }
    }
}
