package com.asp.scholar.repo;

import com.asp.scholar.grant.Grant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/** 资格仓储：唯一约束 uk_grant_account 保证“一账号至多一个有效资格”。 */
@Repository
public class GrantRepository {

    private final JdbcTemplate jdbc;

    public GrantRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 依赖数据库唯一约束；冲突抛 DuplicateKeyException，由上层转 409。 */
    public Grant insert(Grant g) {
        jdbc.update("INSERT INTO clm_grant(id, account_id, scholar_id, granted_at) VALUES (?,?,?,?)",
                g.id(), g.accountId(), g.scholarId(), Timestamp.from(g.grantedAt()));
        return g;
    }

    public Optional<Grant> findByAccount(String accountId) {
        List<Grant> list = jdbc.query("SELECT * FROM clm_grant WHERE account_id=?",
                (rs, i) -> new Grant(rs.getString("id"), rs.getString("account_id"),
                        rs.getString("scholar_id"), rs.getTimestamp("granted_at").toInstant()),
                accountId);
        return list.stream().findFirst();
    }

    public boolean exists(String accountId) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM clm_grant WHERE account_id=?", Long.class, accountId);
        return n != null && n > 0;
    }

    public void delete(String accountId) {
        jdbc.update("DELETE FROM clm_grant WHERE account_id=?", accountId);
    }
}
