package com.asp.scholar.api;

import com.asp.commons.http.TraceFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;

/** 经网关提供 HTTP 探针，并保留冻结契约中的纯文本表示。 */
@RestController
public class PingController {
    @GetMapping("/api/v1/ping")
    public ResponseEntity<?> ping(
            @RequestHeader(name = HttpHeaders.ACCEPT, defaultValue = "*/*") String accept,
            HttpServletRequest request) {
        List<MediaType> accepted;
        try {
            accepted = MediaType.parseMediaTypes(accept);
        } catch (InvalidMediaTypeException malformed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, malformed);
        }
        MediaType text = preferredRange(accepted, MediaType.TEXT_PLAIN);
        MediaType json = preferredRange(accepted, MediaType.APPLICATION_JSON);
        double textQuality = text == null ? 0 : text.getQualityValue();
        double jsonQuality = json == null ? 0 : json.getQualityValue();
        if (textQuality == 0 && jsonQuality == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_ACCEPTABLE);
        }
        boolean preferJson = jsonQuality > textQuality
                || (jsonQuality == textQuality && json != null && !json.isWildcardSubtype()
                    && text != null && text.isWildcardSubtype());
        ResponseEntity.BodyBuilder response = ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .varyBy(HttpHeaders.ACCEPT);
        if (preferJson) {
            return response.contentType(MediaType.APPLICATION_JSON)
                    .body(new PingResponse(0, "OK", "pong", TraceFilter.traceId(request)));
        }
        return response.contentType(MediaType.TEXT_PLAIN).body("pong");
    }

    private static MediaType preferredRange(List<MediaType> accepted, MediaType representation) {
        return accepted.stream().filter(range -> range.includes(representation))
                .max(Comparator.comparingInt(PingController::specificity)
                        .thenComparingDouble(MediaType::getQualityValue))
                .orElse(null);
    }

    private static int specificity(MediaType range) {
        if (range.isWildcardType()) {
            return 0;
        }
        return range.isWildcardSubtype() ? 1 : 2;
    }

    public record PingResponse(int code, String message, String data, String traceId) {
    }
}
