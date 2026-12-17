package com.asp.scholar.domain;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** 门户维护写接口的输入与回执。 */
public final class ScholarWrite {
    private ScholarWrite() {}

    public record DateInput(String value, String precision) {}
    public record PortalCommand(long version, String name, String orcid, List<String> researchFields,
                                boolean namePresent, boolean orcidPresent, boolean fieldsPresent) {}
    public record VisibilityCommand(long version, String portalInformation, String claimEvidence) {}
    public record OutputCreate(String type, String title, String abstractText, List<String> keywords,
                               DateInput relatedDate, JsonNode typeDetails, List<String> sourceReferences) {}
    /** abstractPresent 用于区分“未提交摘要”和“显式清空摘要”。 */
    public record OutputUpdate(long version, String title, DateInput relatedDate, String abstractText,
                               boolean abstractPresent, List<String> keywords, JsonNode typeDetails,
                               List<String> sourceReferences) {}
    public record Receipt(String id, long version) {}
}