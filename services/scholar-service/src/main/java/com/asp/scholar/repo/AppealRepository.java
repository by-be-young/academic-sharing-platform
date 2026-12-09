package com.asp.scholar.repo;

import com.asp.scholar.appeal.AppealStatus;
import com.asp.scholar.appeal.ClaimAppeal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/** 申诉仓储：uk_appeal_claim 保证“每个申请只能申诉一次”。 */
@Repository
public class AppealRepository {

    private final JdbcTemplate jdbc;

    public AppealRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(ClaimAppeal a) {
        jdbc.update("""
                INSERT INTO clm_claim_appeal(id, claim_id, applicant_account_id, status, reason,
                    evidence_ids, review_reason, version, submitted_at, reviewed_at)
                VALUES (?,?,?,?,?,?,?,?,?,?)""",
                a.id(), a.claimId(), a.applicantAccountId(), a.status().name(), a.reason(),
                String.join(",", a.evidenceIds()), a.reviewReason(), a.version(),
                Timestamp.from(a.submittedAt()),
                a.reviewedAt() == null ? null : Timestamp.from(a.reviewedAt()));
    }

    /** 0 表示版本冲突。 */
    public int update(ClaimAppeal a) {
        return jdbc.update("""
                UPDATE clm_claim_appeal SET status=?, review_reason=?, version=?, reviewed_at=?
                WHERE id=? AND version=?""",
                a.status().name(), a.reviewReason(), a.version(),
                a.reviewedAt() == null ? null : Timestamp.from(a.reviewedAt()),
                a.id(), a.version() - 1);
    }

    public Optional<ClaimAppeal> findById(String id) {
        return jdbc.query("SELECT * FROM clm_claim_appeal WHERE id=?", this::map, id).stream().findFirst();
    }

    public Optional<ClaimAppeal> findByClaim(String claimId) {
        return jdbc.query("SELECT * FROM clm_claim_appeal WHERE claim_id=?", this::map, claimId)
                .stream().findFirst();
    }

    public List<ClaimAppeal> findByApplicant(String accountId) {
        return jdbc.query("SELECT * FROM clm_claim_appeal WHERE applicant_account_id=? ORDER BY submitted_at DESC",
                this::map, accountId);
    }

    public List<ClaimAppeal> listForReview(AppealStatus status, int offset, int limit) {
        if (status == null) {
            return jdbc.query("SELECT * FROM clm_claim_appeal ORDER BY submitted_at LIMIT ? OFFSET ?",
                    this::map, limit, offset);
        }
        return jdbc.query("SELECT * FROM clm_claim_appeal WHERE status=? ORDER BY submitted_at LIMIT ? OFFSET ?",
                this::map, status.name(), limit, offset);
    }

    public long countForReview(AppealStatus status) {
        Long n = status == null
                ? jdbc.queryForObject("SELECT COUNT(*) FROM clm_claim_appeal", Long.class)
                : jdbc.queryForObject("SELECT COUNT(*) FROM clm_claim_appeal WHERE status=?",
                        Long.class, status.name());
        return n == null ? 0 : n;
    }

    private ClaimAppeal map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        String ids = rs.getString("evidence_ids");
        return new ClaimAppeal(
                rs.getString("id"),
                rs.getString("claim_id"),
                rs.getString("applicant_account_id"),
                AppealStatus.valueOf(rs.getString("status")),
                rs.getString("reason"),
                ids == null || ids.isBlank() ? List.of() : List.of(ids.split(",")),
                rs.getString("review_reason"),
                rs.getLong("version"),
                rs.getTimestamp("submitted_at").toInstant(),
                rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant());
    }

    public static DuplicateKeyException duplicate() {
        return null;
    }
}
