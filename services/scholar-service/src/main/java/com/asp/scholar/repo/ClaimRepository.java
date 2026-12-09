package com.asp.scholar.repo;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 认领申请仓储（JDBC）。乐观锁：UPDATE ... WHERE id=? AND version=?。 */
@Repository
public class ClaimRepository {

    private static final RowMapper<Claim> MAPPER = (ResultSet rs, int i) -> new Claim(
            rs.getString("id"),
            rs.getString("scholar_id"),
            rs.getString("applicant_account_id"),
            ClaimStatus.valueOf(rs.getString("status")),
            rs.getString("queue_state"),
            split(rs.getString("missing_conditions")),
            rs.getString("review_reason"),
            rs.getLong("version"),
            toInstant(rs.getTimestamp("submitted_at")),
            toInstant(rs.getTimestamp("reviewed_at")),
            rs.getString("previous_application_id"));

    private final JdbcTemplate jdbc;

    public ClaimRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Claim c) {
        jdbc.update("""
                INSERT INTO clm_claim_request(id, scholar_id, applicant_account_id, status, queue_state,
                    missing_conditions, review_reason, version, submitted_at, reviewed_at, previous_application_id)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)""",
                c.id(), c.scholarId(), c.applicantAccountId(), c.status().name(), c.queueState(),
                String.join(",", c.missingConditions()), c.reviewReason(), c.version(),
                Timestamp.from(c.submittedAt()), c.reviewedAt() == null ? null : Timestamp.from(c.reviewedAt()),
                c.previousApplicationId());
    }

    /** 返回受影响行数；0 表示版本冲突。 */
    public int update(Claim c) {
        return jdbc.update("""
                UPDATE clm_claim_request SET status=?, queue_state=?, missing_conditions=?, review_reason=?,
                    version=?, reviewed_at=?
                WHERE id=? AND version=?""",
                c.status().name(), c.queueState(), String.join(",", c.missingConditions()), c.reviewReason(),
                c.version(), c.reviewedAt() == null ? null : Timestamp.from(c.reviewedAt()),
                c.id(), c.version() - 1);
    }

    public Optional<Claim> findById(String id) {
        return jdbc.query("SELECT * FROM clm_claim_request WHERE id=?", MAPPER, id).stream().findFirst();
    }

    public Optional<Claim> findActive(String accountId, String scholarId) {
        return jdbc.query("""
                SELECT * FROM clm_claim_request
                WHERE applicant_account_id=? AND scholar_id=?
                  AND status NOT IN ('APPROVED','REJECTED','EXPIRED')""",
                MAPPER, accountId, scholarId).stream().findFirst();
    }

    public List<Claim> findByApplicant(String accountId) {
        return jdbc.query("SELECT * FROM clm_claim_request WHERE applicant_account_id=? ORDER BY submitted_at DESC",
                MAPPER, accountId);
    }

    public List<Claim> listForReview(ClaimStatus status, int offset, int limit) {
        if (status == null) {
            return jdbc.query("SELECT * FROM clm_claim_request ORDER BY submitted_at LIMIT ? OFFSET ?",
                    MAPPER, limit, offset);
        }
        return jdbc.query("SELECT * FROM clm_claim_request WHERE status=? ORDER BY submitted_at LIMIT ? OFFSET ?",
                MAPPER, status.name(), limit, offset);
    }

    public long countForReview(ClaimStatus status) {
        Long n = status == null
                ? jdbc.queryForObject("SELECT COUNT(*) FROM clm_claim_request", Long.class)
                : jdbc.queryForObject("SELECT COUNT(*) FROM clm_claim_request WHERE status=?",
                        Long.class, status.name());
        return n == null ? 0 : n;
    }

    public int expireBefore(Instant cutoff) {
        return jdbc.update("""
                UPDATE clm_claim_request SET status='EXPIRED', version=version+1, reviewed_at=?
                WHERE status='PENDING_CONDITIONS' AND submitted_at < ?""",
                Timestamp.from(Instant.now()), Timestamp.from(cutoff));
    }

    public Optional<Claim> findIdempotent(String accountId, String key) {
        List<String> ids = jdbc.queryForList(
                "SELECT claim_id FROM clm_idempotency WHERE account_id=? AND idem_key=?",
                String.class, accountId, key);
        return ids.stream().findFirst().flatMap(this::findById);
    }

    public void saveIdempotent(String accountId, String key, String claimId) {
        jdbc.update("INSERT INTO clm_idempotency(account_id, idem_key, claim_id, created_at) VALUES (?,?,?,?)",
                accountId, key, claimId, Timestamp.from(Instant.now()));
    }

    private static List<String> split(String v) {
        return v == null || v.isBlank() ? List.of() : List.of(v.split(","));
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
