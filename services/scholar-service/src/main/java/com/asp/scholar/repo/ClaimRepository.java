package com.asp.scholar.repo;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimStatus;
import com.asp.scholar.util.Ids;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 申请/申诉仓储，列名与 database/schema.sql 的 clm_claim_request 一致。 */
@Repository
public class ClaimRepository {

    private static final String SELECT = """
            SELECT r.*,
                   (SELECT rv.reason FROM clm_claim_review rv WHERE rv.claim_id = r.id
                    ORDER BY rv.reviewed_at DESC, rv.id DESC LIMIT 1) AS latest_reason,
                   (SELECT rv.reviewed_at FROM clm_claim_review rv WHERE rv.claim_id = r.id
                    ORDER BY rv.reviewed_at DESC, rv.id DESC LIMIT 1) AS latest_reviewed_at
            FROM clm_claim_request r\s""";

    private static final RowMapper<Claim> MAPPER = (ResultSet rs, int i) -> new Claim(
            String.valueOf(rs.getLong("id")),
            String.valueOf(rs.getLong("scholar_id")),
            String.valueOf(rs.getLong("account_id")),
            rs.getString("request_kind"),
            rs.getObject("parent_claim_id") == null ? null : String.valueOf(rs.getLong("parent_claim_id")),
            ClaimStatus.valueOf(rs.getString("status").toUpperCase()),
            rs.getString("queue_state"),
            split(rs.getString("missing_conditions")),
            rs.getString("latest_reason"),
            rs.getLong("version"),
            toInstant(rs.getTimestamp("submitted_at")),
            toInstant(rs.getTimestamp("latest_reviewed_at")),
            rs.getObject("previous_application_id") == null ? null
                    : String.valueOf(rs.getLong("previous_application_id")));

    private final JdbcTemplate jdbc;

    public ClaimRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Claim c) {
        jdbc.update("""
                INSERT INTO clm_claim_request(id, account_id, scholar_id, request_kind, parent_claim_id,
                    previous_application_id, applicant_snapshot, selected_output_ids, status, queue_state,
                    reason, missing_conditions, submitted_at, conditions_due_at, version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                Long.parseLong(c.id()), Long.parseLong(c.applicantAccountId()), Long.parseLong(c.scholarId()),
                c.requestKind(), toLong(c.parentClaimId()), toLong(c.previousApplicationId()),
                null, null, c.status().wireName(), c.queueState(), null,
                toJson(c.missingConditions()), Timestamp.from(c.submittedAt()),
                c.status() == ClaimStatus.PENDING_CONDITIONS
                        ? Timestamp.from(c.submittedAt().plusSeconds(7 * 24 * 3600)) : null,
                c.version());
    }

    /** 0 表示版本冲突。 */
    public int update(Claim c) {
        return jdbc.update("""
                UPDATE clm_claim_request SET status=?, queue_state=?, missing_conditions=?, version=?
                WHERE id=? AND version=?""",
                c.status().wireName(), c.queueState(), toJson(c.missingConditions()), c.version(),
                Long.parseLong(c.id()), c.version() - 1);
    }

    /** 申诉写入：额外落 reason 列。 */
    public void insertAppeal(Claim c, String reason) {
        jdbc.update("""
                INSERT INTO clm_claim_request(id, account_id, scholar_id, request_kind, parent_claim_id,
                    previous_application_id, applicant_snapshot, selected_output_ids, status, queue_state,
                    reason, missing_conditions, submitted_at, conditions_due_at, version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                Long.parseLong(c.id()), Long.parseLong(c.applicantAccountId()), Long.parseLong(c.scholarId()),
                c.requestKind(), toLong(c.parentClaimId()), null, null, null,
                c.status().wireName(), c.queueState(), reason, null, Timestamp.from(c.submittedAt()),
                null, c.version());
    }

    public String appealReason(String claimId) {
        List<String> reasons = jdbc.queryForList("SELECT reason FROM clm_claim_request WHERE id=?",
                String.class, Long.parseLong(claimId));
        return reasons.stream().findFirst().orElse(null);
    }

    public Optional<Claim> findById(String id) {
        return jdbc.query(SELECT + " WHERE r.id=?", MAPPER, Long.parseLong(id)).stream().findFirst();
    }

    public Optional<Claim> findActive(String accountId, String scholarId) {
        return jdbc.query(SELECT + """
                 WHERE r.account_id=? AND r.scholar_id=? AND r.request_kind='claim'
                   AND r.status NOT IN ('approved','rejected','expired')""",
                MAPPER, Long.parseLong(accountId), Long.parseLong(scholarId)).stream().findFirst();
    }

    public List<Claim> findByApplicant(String accountId, String kind) {
        return jdbc.query(SELECT + " WHERE r.account_id=? AND r.request_kind=? ORDER BY r.submitted_at DESC",
                MAPPER, Long.parseLong(accountId), kind);
    }

    public List<Claim> listForReview(ClaimStatus status, String kind, int offset, int limit) {
        if (status == null) {
            return jdbc.query(SELECT + " WHERE r.request_kind=? ORDER BY r.submitted_at LIMIT ? OFFSET ?",
                    MAPPER, kind, limit, offset);
        }
        return jdbc.query(SELECT + """
                 WHERE r.request_kind=? AND r.status=? ORDER BY r.submitted_at LIMIT ? OFFSET ?""",
                MAPPER, kind, status.wireName(), limit, offset);
    }

    public long countForReview(ClaimStatus status, String kind) {
        Long n = status == null
                ? jdbc.queryForObject("SELECT COUNT(*) FROM clm_claim_request WHERE request_kind=?",
                        Long.class, kind)
                : jdbc.queryForObject("SELECT COUNT(*) FROM clm_claim_request WHERE request_kind=? AND status=?",
                        Long.class, kind, status.wireName());
        return n == null ? 0 : n;
    }

    public int expireBefore(Instant cutoff) {
        return jdbc.update("""
                UPDATE clm_claim_request SET status='expired', version=version+1
                WHERE status='pending_conditions' AND submitted_at < ?""", Timestamp.from(cutoff));
    }

    public Optional<Claim> findAppealOf(String claimId) {
        return jdbc.query(SELECT + " WHERE r.request_kind='appeal' AND r.parent_claim_id=?",
                MAPPER, Long.parseLong(claimId)).stream().findFirst();
    }

    public Optional<Claim> findIdempotent(String accountId, String key) {
        List<Long> ids = jdbc.queryForList(
                "SELECT claim_id FROM clm_idempotency WHERE account_id=? AND idem_key=?",
                Long.class, Long.parseLong(accountId), key);
        return ids.stream().findFirst().flatMap(id -> findById(String.valueOf(id)));
    }

    public void saveIdempotent(String accountId, String key, String claimId) {
        jdbc.update("INSERT INTO clm_idempotency(account_id, idem_key, claim_id, created_at) VALUES (?,?,?,?)",
                Long.parseLong(accountId), key, Long.parseLong(claimId), Timestamp.from(Instant.now()));
    }

    public void insertReview(String claimId, String applicantId, String reviewerId, String decision,
                             boolean clear, boolean valid, boolean consistent, String reason, Instant at) {
        jdbc.update("""
                INSERT INTO clm_claim_review(id, claim_id, applicant_id, reviewer_id, decision,
                    check_clear, check_valid, check_consistent, reason, reviewed_at)
                VALUES (?,?,?,?,?,?,?,?,?,?)""",
                Ids.next(), Long.parseLong(claimId), Long.parseLong(applicantId), Long.parseLong(reviewerId),
                decision, clear, valid, consistent, reason, Timestamp.from(at));
    }

    private static Long toLong(String v) {
        return v == null ? null : Long.parseLong(v);
    }

    private static final String Q = String.valueOf((char) 34);

    private static String toJson(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.stream().map(v -> Q + v + Q)
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private static List<String> split(String v) {
        if (v == null || v.isBlank() || "[]".equals(v)) {
            return List.of();
        }
        String body = v.trim().substring(1, v.trim().length() - 1);
        if (body.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(body.split(","))
                .map(s -> s.replace(Q, "").trim())
                .toList();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
