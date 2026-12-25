package com.asp.scholar.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 门户档案、逐面板状态和只读成果响应。 */
public final class ScholarPortal {
    private ScholarPortal() {}

    public record Scholar(String id, String name, List<String> institutionNames, String claimState, String orcid) {}
    public record Profile(Scholar scholar, long version, boolean restricted, String ownerId, String grantId) {
        public boolean belongsTo(String accountId) {
            return accountId != null && accountId.equals(ownerId);
        }

        public Instant updatedAt() {
            return Instant.ofEpochSecond(Math.floorDiv(version, 1_000_000), Math.floorMod(version, 1_000_000) * 1_000L);
        }
    }
    public record PanelData<T>(T value, Instant dataAsOf) {}
    public record PanelStatus(String state, String dataAsOf) {}
    public record Portal(Scholar scholar, List<String> researchFields, Map<String, Long> outputCounts,
                         Map<String, PanelStatus> panelStatus, long version) {}
    public record RelatedDate(String value, String precision) {}
    public record SignedAuthor(String id, String name, List<String> institutionNames) {}
    public record IndexedOutput(String id, String type, String title, RelatedDate relatedDate, Long citationCount,
                                List<SignedAuthor> authors) {}
    public record OutputPage(List<IndexedOutput> items, long total) {}
    public record Author(String id, String name, List<String> institutionNames, String claimState) {}
    public record CoauthorPage(List<Author> items, long total, int page, int size, String snapshotId) {}
    public record OutputSummary(String id, String type, String title, List<Author> authors,
                                RelatedDate relatedDate, Long citationCount) {}
    public record Outputs(List<OutputSummary> items, long total, int page, int size, String nextCursor) {}
    public record Timeline(List<OutputSummary> items, long total, int page, int size) {}
    public record MissingItem(String kind, String field, String targetId) {}
    public record Completeness(List<MissingItem> missingItems) {}

    public static final class Unavailable extends RuntimeException {
        public Unavailable(String message) { super(message); }
        public Unavailable(String message, Throwable cause) { super(message, cause); }
    }

    public static final class Missing extends RuntimeException {}
    public static final class Forbidden extends RuntimeException {}
    public static final class Unauthenticated extends RuntimeException {}
    public static final class Invalid extends RuntimeException {}
}
