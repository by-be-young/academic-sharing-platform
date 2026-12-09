package com.asp.scholar.repo;

import com.asp.scholar.evidence.Evidence;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 材料元数据仓储（表 clm_claim_material）。 */
@Repository
public class EvidenceRepository {

    private final JdbcTemplate jdbc;

    public EvidenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Evidence e, String objectKey, Instant deleteAfter) {
        jdbc.update("""
                INSERT INTO clm_claim_material(id, claim_id, uploader_id, object_key, file_type, byte_size,
                    created_at, bound_at, delete_after)
                VALUES (?,?,?,?,?,?,?,?,?)""",
                Long.parseLong(e.id()), e.claimId() == null ? null : Long.parseLong(e.claimId()),
                Long.parseLong(e.uploaderId()), objectKey, e.fileType(), e.byteSize(),
                Timestamp.from(e.createdAt()), null, Timestamp.from(deleteAfter));
    }

    public void bind(String claimId, List<String> ids, Instant boundAt) {
        for (String id : ids) {
            jdbc.update("UPDATE clm_claim_material SET claim_id=?, bound_at=? WHERE id=?",
                    Long.parseLong(claimId), Timestamp.from(boundAt), Long.parseLong(id));
        }
    }

    public List<Evidence> findByClaim(String claimId) {
        return jdbc.query("SELECT * FROM clm_claim_material WHERE claim_id=?", this::map, Long.parseLong(claimId));
    }

    public Optional<Evidence> findById(String id) {
        return jdbc.query("SELECT * FROM clm_claim_material WHERE id=?", this::map, Long.parseLong(id))
                .stream().findFirst();
    }

    public String objectKey(String id) {
        return jdbc.queryForObject("SELECT object_key FROM clm_claim_material WHERE id=?",
                String.class, Long.parseLong(id));
    }

    public long sumBytes(List<String> ids) {
        long total = 0;
        for (String id : ids) {
            Long b = jdbc.queryForObject("SELECT byte_size FROM clm_claim_material WHERE id=?",
                    Long.class, Long.parseLong(id));
            if (b == null) {
                throw new IllegalArgumentException("材料不存在: " + id);
            }
            total += b;
        }
        return total;
    }

    private Evidence map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Evidence(String.valueOf(rs.getLong("id")),
                String.valueOf(rs.getLong("uploader_id")),
                rs.getString("file_type"),
                rs.getLong("byte_size"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getObject("claim_id") == null ? null : String.valueOf(rs.getLong("claim_id")),
                rs.getTimestamp("bound_at") == null ? null : rs.getTimestamp("bound_at").toInstant());
    }
}
