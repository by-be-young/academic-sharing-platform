package com.asp.scholar.repo;

import com.asp.scholar.evidence.Evidence;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/** 材料元数据仓储；内容在对象存储，库里只存 storage_ref。 */
@Repository
public class EvidenceRepository {

    private final JdbcTemplate jdbc;

    public EvidenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Evidence e, String storageRef) {
        jdbc.update("""
                INSERT INTO clm_claim_material(id, claim_id, owner_account_id, content_type, bytes, storage_ref, created_at)
                VALUES (?,?,?,?,?,?,?)""",
                e.id(), e.boundClaimId(), e.ownerAccountId(), e.contentType(), e.bytes(), storageRef,
                Timestamp.from(e.createdAt()));
    }

    public void bind(String claimId, List<String> ids) {
        for (String id : ids) {
            jdbc.update("UPDATE clm_claim_material SET claim_id=? WHERE id=?", claimId, id);
        }
    }

    public List<Evidence> findByClaim(String claimId) {
        return jdbc.query("SELECT * FROM clm_claim_material WHERE claim_id=?", this::map, claimId);
    }

    public Optional<Evidence> findById(String id) {
        return jdbc.query("SELECT * FROM clm_claim_material WHERE id=?", this::map, id).stream().findFirst();
    }

    public String storageRef(String id) {
        return jdbc.queryForObject("SELECT storage_ref FROM clm_claim_material WHERE id=?", String.class, id);
    }

    public long sumBytes(List<String> ids) {
        long total = 0;
        for (String id : ids) {
            Long b = jdbc.queryForObject("SELECT bytes FROM clm_claim_material WHERE id=?", Long.class, id);
            if (b == null) {
                throw new IllegalArgumentException("材料不存在: " + id);
            }
            total += b;
        }
        return total;
    }

    private Evidence map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Evidence(rs.getString("id"), rs.getString("owner_account_id"), rs.getString("content_type"),
                rs.getLong("bytes"), rs.getTimestamp("created_at").toInstant(), rs.getString("claim_id"));
    }
}
