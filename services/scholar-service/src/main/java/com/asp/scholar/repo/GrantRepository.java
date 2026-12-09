package com.asp.scholar.repo;

import com.asp.scholar.grant.Grant;
import com.asp.scholar.util.Ids;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 授权仓储（表 clm_portal_grant）：撤销用 revoked_at，活跃唯一性由服务/唯一索引保证。 */
@Repository
public class GrantRepository {

    private final JdbcTemplate jdbc;

    public GrantRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Grant insert(String claimId, String accountId, String scholarId) {
        Grant g = new Grant(String.valueOf(Ids.next()), claimId, accountId, scholarId, Instant.now(), null);
        jdbc.update("INSERT INTO clm_portal_grant(id, claim_id, account_id, scholar_id, granted_at, revoked_at) "
                        + "VALUES (?,?,?,?,?,NULL)",
                Long.parseLong(g.id()), Long.parseLong(claimId), Long.parseLong(accountId),
                Long.parseLong(scholarId), Timestamp.from(g.grantedAt()));
        return g;
    }

    public Optional<Grant> findActive(String accountId) {
        List<Grant> list = jdbc.query("SELECT * FROM clm_portal_grant WHERE account_id=? AND revoked_at IS NULL",
                (rs, i) -> new Grant(String.valueOf(rs.getLong("id")),
                        String.valueOf(rs.getLong("claim_id")),
                        String.valueOf(rs.getLong("account_id")),
                        String.valueOf(rs.getLong("scholar_id")),
                        rs.getTimestamp("granted_at").toInstant(),
                        rs.getTimestamp("revoked_at") == null ? null : rs.getTimestamp("revoked_at").toInstant()),
                Long.parseLong(accountId));
        return list.stream().findFirst();
    }

    public boolean exists(String accountId) {
        return findActive(accountId).isPresent();
    }

    public void revoke(String accountId) {
        jdbc.update("UPDATE clm_portal_grant SET revoked_at=? WHERE account_id=? AND revoked_at IS NULL",
                Timestamp.from(Instant.now()), Long.parseLong(accountId));
    }
}
