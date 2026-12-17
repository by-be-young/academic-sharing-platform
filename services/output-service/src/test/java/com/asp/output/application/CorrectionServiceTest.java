package com.asp.output.application;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

class CorrectionServiceTest {
    private final CorrectionStore store = (outputId, accountId, description, sources, trace, key) ->
            new CorrectionStore.Receipt("7", "submitted");
    private final CorrectionService service = new CorrectionService(store);

    @Test
    void acceptsValidCorrection() {
        var receipt = service.submit("1", null, "  标题有误  ",
                List.of("https://example.org/a"), "t", "correction-1");
        assertEquals("7", receipt.id());
    }

    @Test
    void rejectsBlankDescriptionAndBadSources() {
        assertThrows(ApiException.class, () -> service.submit("1", null, " ", List.of(), "t", "key"));
        assertThrows(ApiException.class, () -> service.submit("1", null, "问题", null, "t", "key"));
        assertThrows(ApiException.class, () -> service.submit("1", null, "问题",
                List.of("ftp://example.org/a"), "t", "key"));
        assertThrows(ApiException.class, () -> service.submit("1", null, "问题",
                List.of("https://example.org/a", "HTTPS://EXAMPLE.ORG/A"), "t", "key"));
        assertThrows(ApiException.class, () -> service.submit("1", null, "问题", List.of(), "t", " "));
    }
}
