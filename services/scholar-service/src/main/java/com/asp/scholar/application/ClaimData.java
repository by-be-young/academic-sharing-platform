package com.asp.scholar.application;

import com.asp.scholar.domain.ClaimRules.*;
import java.time.Instant;
import java.util.List;

/** 认领命令、持久化记录及客户端可见视图。 */
public final class ClaimData {
    private ClaimData() {}

    public record Actor(long id, boolean canReview) {}
    public record Snapshot(String applicantName, String institution, String contactEmail, String statement) {}
    public record Submit(long scholarId, List<Long> evidenceIds, Long previousApplicationId,
                         Snapshot snapshot, List<Long> selectedOutputIds) {}
    public record Supplement(long version, List<Long> evidenceIds) {}
    public record Review(long version, Decision decision, String reason,
                         boolean checkClear, boolean checkValid, boolean checkConsistent) {}

    /** 受理类型：认领申请或申诉，对应 clm_claim_request.request_kind。 */
    public enum Kind { claim, appeal }

    public record Claim(long id, long account, long scholar, Long previous, Status status, Queue queue,
                        long version, Instant submittedAt, Instant dueAt, Kind kind, Long parent) {
        public Claim(long id, long account, long scholar, Long previous, Status status, Queue queue,
                     long version, Instant submittedAt, Instant dueAt) {
            this(id, account, scholar, previous, status, queue, version, submittedAt, dueAt, Kind.claim, null);
        }
    }

    public record Appeal(long version, String reason, List<Long> evidenceIds) {}
    public record AppealView(String id, String claimId, Status status, String reason, List<String> evidenceIds,
                             long version, Instant submittedAt, String reviewReason) {}
    public record AppealPage(List<AppealView> items, long total, int page, int size) {}
    public record ReviewResult(String reason, Instant at) {}
    public record Material(long id, long uploader, Long claim, String key, Format format, int bytes,
                           Instant deleteAfter, boolean removed) {
        public Evidence evidence() {
            return new Evidence(Long.toString(id), format.mediaType, bytes);
        }
    }

    public record Evidence(String id, String mediaType, int sizeBytes) {}
    public record Summary(String id, String scholarId, Status status, Queue queueState, List<String> missingConditions,
                          String reviewReason, long version, Instant submittedAt, Instant reviewedAt) {}
    public record Page(List<Summary> items, long total, int page, int size) {}
    public record Download(Format format, byte[] bytes) {}
}
