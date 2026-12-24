package com.asp.scholar.application;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.scholar.domain.ScholarWrite.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ScholarWriteServiceTest {
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicReference<OutputCreate> created = new AtomicReference<>();
    private final ScholarWriteStore store = new ScholarWriteStore() {
        @Override public Receipt updatePortal(String scholarId, String accountId, PortalCommand command, String key, String trace) {
            return new Receipt(scholarId, 2);
        }
        @Override public Receipt setVisibility(String scholarId, String accountId, VisibilityCommand command, String key, String trace) {
            return new Receipt(scholarId, 2);
        }
        @Override public Receipt createOutput(String scholarId, String accountId, OutputCreate command, String key, String trace) {
            created.set(command);
            return new Receipt("9", 1);
        }
        @Override public Receipt updateOutput(String scholarId, String outputId, String accountId, OutputUpdate command, String key, String trace) {
            return new Receipt(outputId, 2);
        }
        @Override public Receipt unlinkOutput(String scholarId, String outputId, String accountId, long version, String key, String trace) {
            return new Receipt(outputId, version + 1);
        }
    };
    private final ScholarWriteService service = new ScholarWriteService(store);

    private ObjectNode details(String type) {
        ObjectNode node = json.createObjectNode();
        node.put("type", type);
        if (type.equals("paper")) {
            node.putNull("doi");
            node.putNull("venue");
        }
        if (type.equals("patent")) node.put("patentNumber", "CN-1");
        if (type.equals("project")) node.put("projectNumber", "P-1");
        if (type.equals("award")) node.put("awardName", "奖项");
        return node;
    }

    private OutputCreate create(String type) {
        return new OutputCreate(type, "标题", null, List.of("检索"),
                new DateInput("2025", "year"), details(type), List.of("https://example.org/a"));
    }

    @Test
    void acceptsAllFourTypesWithMatchingDetails() {
        for (String type : List.of("paper", "patent", "project", "award")) {
            assertEquals("9", service.createOutput("1", "7", create(type), "key", "t").id());
        }
        assertEquals("award", created.get().type());
    }

    @Test
    void rejectsInvalidPortalValues() {
        assertThrows(ApiException.class, () -> service.updatePortal("1", null,
                new PortalCommand(1, "名称", null, null, true, false, false), "key", "t"));
        assertThrows(ApiException.class, () -> service.updatePortal("1", "7",
                new PortalCommand(1, " ", null, null, true, false, false), "key", "t"));
        assertThrows(ApiException.class, () -> service.updatePortal("1", "7",
                new PortalCommand(1, "名称", "bad", null, true, true, false), "key", "t"));
        assertThrows(ApiException.class, () -> service.updatePortal("1", "7",
                new PortalCommand(1, null, null, null, false, false, false), "key", "t"));
    }

    @Test
    void rejectsInvalidDatesSourcesAndDetails() {
        assertThrows(ApiException.class, () -> service.createOutput("1", "7",
                new OutputCreate("paper", "标题", null, null, new DateInput("2025-13", "month"),
                        details("paper"), List.of("https://example.org")), "key", "t"));
        assertThrows(ApiException.class, () -> service.createOutput("1", "7",
                new OutputCreate("paper", "标题", null, null, new DateInput("2025", "year"),
                        details("paper"), List.of("ftp://example.org")), "key", "t"));
        for (var invalidDate : List.of(new DateInput("0000", "year"), new DateInput("0000-01", "month"),
                new DateInput("0000-01-01", "day"))) {
            assertThrows(ApiException.class, () -> service.createOutput("1", "7",
                    new OutputCreate("paper", "标题", null, null, invalidDate,
                            details("paper"), List.of("https://example.org")), "key", "t"));
        }
        assertThrows(ApiException.class, () -> service.createOutput("1", "7",
                new OutputCreate("paper", "标题", null, null, new DateInput("2025", "year"),
                        details("patent"), List.of("https://example.org")), "key", "t"));
        assertThrows(ApiException.class, () -> service.createOutput("1", "7",
                new OutputCreate("award", "标题", null, null, new DateInput("2025", "year"),
                        json.createObjectNode().put("type", "award"), List.of("https://example.org")), "key", "t"));
    }

    @Test
    void validatesVisibilityAndUpdateBounds() {
        assertThrows(ApiException.class, () -> service.setVisibility("1", "7",
                new VisibilityCommand(1, "private", "authorized_only"), "key", "t"));
        assertThrows(ApiException.class, () -> service.setVisibility("1", "7",
                new VisibilityCommand(1, "public", "public"), "key", "t"));
        assertThrows(ApiException.class, () -> service.updateOutput("1", "9", "7",
                new OutputUpdate(1, null, null, null, null, null, null), "key", "t"));
    }

    @Test
    void validatesNestedContractFieldsAndDatePrecision() throws Exception {
        var paper = json.readTree("""
                {"type":"paper","doi":null,"venue":"期刊","keywords":["领域"],"citationCount":3}
                """);
        var patent = json.readTree("""
                {"type":"patent","patentNumber":null,"applicants":["机构"],"inventors":["学者"],
                 "applicationDate":{"value":"2026-01-02","precision":"day"},
                 "grantDate":{"value":null,"precision":"unknown"},"legalStatus":null}
                """);
        var project = json.readTree("""
                {"type":"project","projectNumber":null,"principal":null,"category":null,
                 "startDate":{"value":"2026-01-01","precision":"day"},
                 "endDate":{"value":null,"precision":"unknown"}}
                """);
        var award = json.readTree("""
                {"type":"award","awardName":"奖项","awardYear":2026,"level":null,
                 "recipients":["学者"],"relatedOutputIds":["1"]}
                """);
        for (var detail : List.of(paper, patent, project, award)) {
            service.createOutput("1", "7", new OutputCreate(detail.path("type").asText(), "标题", null,
                    List.of(), new DateInput("2026-01", "month"), detail, List.of("https://example.org/source")), "key", "t");
        }
        for (String invalid : List.of(
                "{\"doi\":42}", "{\"keywords\":null}", "{\"keywords\":[42]}",
                "{\"citationCount\":-1}", "{\"citationCount\":1.5}", "{\"awardYear\":10000}",
                "{\"applicationDate\":null}",
                "{\"applicationDate\":{\"value\":\"2026\",\"precision\":\"year\"}}",
                "{\"applicationDate\":{\"value\":\"0000-01-02\",\"precision\":\"day\"}}",
                "{\"grantDate\":{\"value\":\"2026-02-30\",\"precision\":\"day\"}}")) {
            var details = (ObjectNode) paper.deepCopy();
            details.setAll((ObjectNode) json.readTree(invalid));
            assertThrows(ApiException.class, () -> service.createOutput("1", "7",
                    new OutputCreate("paper", "标题", null, null, new DateInput("2026", "year"), details,
                            List.of("https://example.org/source")), "key", "t"));
        }
    }
}
