package com.asp.scholar.infrastructure.persistence;

import com.asp.scholar.application.ClaimPorts.*;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ClaimRules.*;
import com.asp.scholar.infrastructure.PrivateCipher;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import static com.asp.scholar.application.ClaimData.*;
import static com.asp.scholar.domain.ClaimProblem.require;

/** 认领 SQL 映射。审核队列的读改写受所属学者行锁保护。 */
final class JdbcClaimSession implements Session {
    private static final String CLAIMS = " FROM clm_claim_request WHERE request_kind='claim' AND ";
    private static final String APPEALS = " FROM clm_claim_request WHERE request_kind='appeal' AND ";
    private static final String ACTIVE_QUEUE = "status='pending_review'";
    private final Connection connection;
    private final ObjectMapper json;
    private final PrivateCipher cipher;

    JdbcClaimSession(Connection connection, ObjectMapper json, PrivateCipher cipher) {
        this.connection = connection;
        this.json = json;
        this.cipher = cipher;
    }

    @Override
    public void lockRequest(String scope) {
        Integer locked = one("SELECT GET_LOCK(?, 0)", row -> row.getInt(1), scope);
        require(locked != null && locked == 1, 40906, "相同幂等键的请求处理中");
    }

    @Override
    public Replay replay(String scope) {
        return one("SELECT * FROM clm_idempotency WHERE scope_hash=?", row -> new Replay(
                row.getString("payload_hash"), row.getInt("http_status"), row.getString("location"),
                open(row.getString("response_data"), "replay:" + scope), instant(row, "expires_at")), scope);
    }

    @Override
    public void remember(String scope, Replay replay) {
        update("DELETE FROM clm_idempotency WHERE scope_hash=?", scope);
        update("""
                INSERT INTO clm_idempotency(scope_hash, payload_hash, http_status, location, response_data, expires_at)
                VALUES(?,?,?,?,?,?)
                """, scope, replay.digest(), replay.status(), replay.location(),
                seal(replay.data(), "replay:" + scope), replay.expiresAt());
    }

    @Override
    public void lockAccount(long account) {
        update("""
                INSERT INTO clm_account_guard(account_id) VALUES(?)
                ON DUPLICATE KEY UPDATE account_id=clm_account_guard.account_id
                """, account);
    }

    @Override
    public boolean lockScholar(long scholar) {
        return one("SELECT id FROM sch_scholar WHERE id=? FOR UPDATE", row -> row.getLong(1), scholar) != null;
    }

    @Override
    public boolean hasAccountGrant(long account) {
        return one("SELECT 1 FROM clm_portal_grant WHERE account_id=? AND revoked_at IS NULL", row -> 1, account) != null;
    }

    @Override
    public boolean hasScholarGrant(long scholar) {
        return one("SELECT 1 FROM clm_portal_grant WHERE scholar_id=? AND revoked_at IS NULL", row -> 1, scholar) != null;
    }

    @Override
    public List<String> candidateTypes(long scholar, List<Long> selected) {
        if (selected.isEmpty()) {
            return List.of();
        }
        var parameters = new ArrayList<Object>();
        parameters.add(scholar);
        parameters.addAll(selected);
        var placeholders = new StringJoiner(",");
        selected.forEach(ignored -> placeholders.add("?"));
        return query("""
                 SELECT o.output_type FROM out_output o
                 WHERE o.is_public=TRUE AND o.deleted=FALSE AND o.`merged_into` IS NULL
                 AND EXISTS (SELECT 1 FROM out_output_author a WHERE a.scholar_id=? AND a.output_id=o.id)
                 AND o.id IN (
                 """ + placeholders + ")", row -> row.getString(1), parameters.toArray());
    }

    @Override
    public Claim claim(long id) {
        return one("SELECT *" + CLAIMS + "id=?", this::claim, id);
    }

    @Override
    public Claim appeal(long id) {
        return one("SELECT *" + APPEALS + "id=?", this::claim, id);
    }

    @Override
    public Claim appealOf(long parent) {
        return one("SELECT *" + APPEALS + "parent_claim_id=? ORDER BY submitted_at DESC,id DESC LIMIT 1",
                this::claim, parent);
    }

    @Override
    public List<Claim> appealPage(Long account, long offset, int limit) {
        String filter = account == null ? "status='pending_review'" : "account_id=?";
        String order = " ORDER BY submitted_at, id LIMIT ? OFFSET ?";
        return account == null
                ? query("SELECT *" + APPEALS + filter + order, this::claim, limit, offset)
                : query("SELECT *" + APPEALS + filter + order, this::claim, account, limit, offset);
    }

    @Override
    public long countAppeals(Long account) {
        return account == null
                ? one("SELECT COUNT(*)" + APPEALS + "status='pending_review'", row -> row.getLong(1))
                : one("SELECT COUNT(*)" + APPEALS + "account_id=?", row -> row.getLong(1), account);
    }

    @Override
    public List<Claim> appealReviewPage(Status status, long offset, int limit) {
        return status == null
                ? query("SELECT *" + APPEALS + "1=1 ORDER BY submitted_at, id LIMIT ? OFFSET ?",
                        this::claim, limit, offset)
                : query("SELECT *" + APPEALS + "status=? ORDER BY submitted_at, id LIMIT ? OFFSET ?",
                        this::claim, status, limit, offset);
    }

    @Override
    public long countAppealsForReview(Status status) {
        return status == null
                ? one("SELECT COUNT(*)" + APPEALS + "1=1", row -> row.getLong(1))
                : one("SELECT COUNT(*)" + APPEALS + "status=?", row -> row.getLong(1), status);
    }

    @Override
    public String appealReason(long appeal) {
        return one("SELECT reason FROM clm_claim_request WHERE id=? AND request_kind='appeal'",
                row -> row.getString(1), appeal);
    }

    @Override
    public void insertAppeal(Claim appeal, String reason, List<Long> evidence) {
        update("""
                INSERT INTO clm_claim_request(id,account_id,scholar_id,request_kind,parent_claim_id,status,
                    queue_state,reason,selected_output_ids,missing_conditions,submitted_at,version)
                VALUES(?,?,?,'appeal',?,?,?,?,?,?,?,?)
                """, appeal.id(), appeal.account(), appeal.scholar(), appeal.parent(), appeal.status(),
                appeal.queue(), reason, write(evidence), write(List.of()), appeal.submittedAt(), appeal.version());
    }

    @Override
    public Claim activeClaim(long account, long scholar) {
        return one("SELECT *" + CLAIMS + """
                account_id=? AND scholar_id=? AND (
                    status IN ('submitted','verifying','pending_conditions','pending_review')
                    OR (status='approved' AND EXISTS (
                        SELECT 1 FROM clm_portal_grant g WHERE g.claim_id=clm_claim_request.id AND g.revoked_at IS NULL
                    ))
                )
                ORDER BY submitted_at DESC, id DESC LIMIT 1
                """, this::claim, account, scholar);
    }

    @Override
    public Claim lastClaim(long account, long scholar) {
        return one("SELECT *" + CLAIMS + "account_id=? AND scholar_id=? ORDER BY submitted_at DESC,id DESC LIMIT 1",
                this::claim, account, scholar);
    }

    @Override
    public Claim nextInQueue(long scholar) {
        return one("SELECT *" + CLAIMS + ACTIVE_QUEUE + " AND scholar_id=? ORDER BY submitted_at, id LIMIT 1",
                this::claim, scholar);
    }

    @Override
    public List<Claim> page(Long account, long offset, int limit) {
        if (account == null) {
            return query("SELECT *" + CLAIMS + ACTIVE_QUEUE + " ORDER BY submitted_at, id LIMIT ? OFFSET ?",
                    this::claim, limit, offset);
        }
        return query("SELECT *" + CLAIMS + "account_id=? ORDER BY submitted_at DESC, id DESC LIMIT ? OFFSET ?",
                this::claim, account, limit, offset);
    }

    @Override
    public long count(Long account) {
        return account == null ? one("SELECT COUNT(*)" + CLAIMS + ACTIVE_QUEUE, row -> row.getLong(1))
                : one("SELECT COUNT(*)" + CLAIMS + "account_id=?", row -> row.getLong(1), account);
    }

    @Override
    public List<Long> expiredClaims(Instant now, Long account) {
        String sql = "SELECT id" + CLAIMS + "status='pending_conditions' AND conditions_due_at<=?";
        String order = " ORDER BY conditions_due_at,id LIMIT 100";
        return account == null ? query(sql + order, row -> row.getLong(1), now)
                : query(sql + " AND account_id=?" + order, row -> row.getLong(1), now, account);
    }

    @Override
    public void insertClaim(Claim claim, Snapshot snapshot, List<Long> selected) {
        var encrypted = Map.of("ciphertext", seal(write(snapshot), "snapshot:" + claim.id()));
        update("""
                INSERT INTO clm_claim_request(id,account_id,scholar_id,previous_application_id,applicant_snapshot,
                    selected_output_ids,status,queue_state,missing_conditions,submitted_at,conditions_due_at,version)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """, claim.id(), claim.account(), claim.scholar(), claim.previous(), write(encrypted),
                write(selected), claim.status(), claim.queue(), write(com.asp.scholar.domain.ClaimRules.missing(claim.status())),
                claim.submittedAt(), claim.dueAt(), claim.version());
    }

    @Override
    public void updateClaim(long id, Status status, Queue queue) {
        update("UPDATE clm_claim_request SET status=?,queue_state=?,missing_conditions=?,version=version+1 WHERE id=?",
                status, queue, write(com.asp.scholar.domain.ClaimRules.missing(status)), id);
    }

    @Override
    public Snapshot snapshot(long id) {
        return one("SELECT applicant_snapshot FROM clm_claim_request WHERE id=?", row -> {
            try {
                String value = row.getString(1);
                if (value == null) {
                    return null;
                }
                var document = json.readTree(value);
                if (document.has("ciphertext")) {
                    return json.readValue(open(document.get("ciphertext").asText(), "snapshot:" + id), Snapshot.class);
                }
                // V1 快照字段也可存为直接的 JSON 键值。
                return json.treeToValue(document, Snapshot.class);
            } catch (JsonProcessingException failure) {
                throw new ClaimProblem(50001, "无法读取申请快照");
            }
        }, id);
    }

    @Override
    public List<Long> selected(long claim) {
        return one("SELECT selected_output_ids FROM clm_claim_request WHERE id=?", row -> {
            try {
                return json.readValue(row.getString(1), new TypeReference<List<Long>>() {});
            } catch (JsonProcessingException failure) {
                throw new ClaimProblem(50001, "无法读取申请成果");
            }
        }, claim);
    }

    @Override
    public ReviewResult result(long claim) {
        return one("""
                SELECT reason, reviewed_at FROM clm_claim_review WHERE claim_id=? ORDER BY reviewed_at DESC,id DESC LIMIT 1
                """, row -> new ReviewResult(row.getString("reason"), instant(row, "reviewed_at")), claim);
    }

    @Override
    public void recordReview(long reviewId, Claim claim, long reviewer, Review decision, Instant now) {
        update("""
                INSERT INTO clm_claim_review(id,claim_id,applicant_id,reviewer_id,decision,check_clear,check_valid,
                    check_consistent,reason,reviewed_at) VALUES(?,?,?,?,?,?,?,?,?,?)
                """, reviewId, claim.id(), claim.account(), reviewer, decision.decision().outcome(),
                decision.checkClear(), decision.checkValid(), decision.checkConsistent(), decision.reason(), now);
    }

    @Override
    public void grant(long grantId, Claim claim, Instant now) {
        update("INSERT INTO clm_portal_grant(id,claim_id,account_id,scholar_id,granted_at) VALUES(?,?,?,?,?)",
                grantId, claim.id(), claim.account(), claim.scholar(), now);
    }

    @Override
    public Material material(long id, boolean lock) {
        return one("SELECT * FROM clm_claim_material WHERE id=?" + (lock ? " FOR UPDATE" : ""), this::material, id);
    }

    @Override
    public List<Material> materials(long claim) {
        return query("SELECT * FROM clm_claim_material WHERE claim_id=? AND removed=FALSE ORDER BY id", this::material, claim);
    }

    @Override
    public void insertMaterial(Material material, Instant now) {
        update("""
                INSERT INTO clm_claim_material(id,uploader_id,object_key,file_type,byte_size,created_at,delete_after)
                VALUES(?,?,?,?,?,?,?)
                """, material.id(), material.uploader(), material.key(), material.format(), material.bytes(), now,
                material.deleteAfter());
    }

    @Override
    public void bind(long material, long claim, Instant now) {
        update("UPDATE clm_claim_material SET claim_id=?,bound_at=?,delete_after=NULL WHERE id=?", claim, now, material);
    }

    @Override
    public void removeFromList(long id) {
        update("UPDATE clm_claim_material SET removed=TRUE WHERE id=?", id);
    }

    @Override
    public void retain(long claim, Instant deleteAfter) {
        update("UPDATE clm_claim_material SET delete_after=? WHERE claim_id=?", deleteAfter, claim);
    }

    @Override
    public List<Long> expiredMaterials(Instant now) {
        return query("SELECT id FROM clm_claim_material WHERE delete_after<=? ORDER BY delete_after LIMIT 100",
                row -> row.getLong(1), now);
    }

    @Override
    public boolean hasObject(String key) {
        return one("SELECT 1 FROM clm_claim_material WHERE object_key=?", row -> 1, key) != null;
    }

    @Override
    public void deleteMaterial(long id) {
        update("DELETE FROM clm_claim_material WHERE id=?", id);
    }

    @Override
    public void audit(long id, String trace, Long actor, String action, String objectType, long objectId,
                      Map<String,?> before, Map<String,?> after, Instant now) {
        update("""
                INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,
                    before_value,after_value,result,created_at) VALUES(?,?,?,?,?,?,?,?,?,'success',?)
                """, id, trace, actor == null ? "system" : "account", actor, action, objectType, Long.toString(objectId),
                before == null ? null : write(before), after == null ? null : write(after), now);
    }

    @Override
    public void event(String id, String trace, String type, long claim, long version, Map<String,?> data, Instant now) {
        String envelope = write(Map.of("eventId", id, "traceId", trace, "eventType", type,
                "occurredAt", now.toString(), "producer", "scholar", "version", 1, "payload", data));
        update("""
                INSERT INTO evt_outbox(event_id,aggregate_type,aggregate_id,aggregate_version,event_type,payload,created_at)
                VALUES(?,'claim',?,?,?,?,?)
                """, id, Long.toString(claim), version, type, envelope, now);
    }

    @Override
    public void pruneReplay(Instant now) {
        update("DELETE FROM clm_idempotency WHERE expires_at<=?", now);
    }

    private Claim claim(ResultSet row) throws SQLException {
        return new Claim(row.getLong("id"), row.getLong("account_id"), row.getLong("scholar_id"),
                row.getObject("previous_application_id", Long.class), Status.valueOf(row.getString("status")),
                Queue.valueOf(row.getString("queue_state")), row.getLong("version"), instant(row, "submitted_at"),
                instant(row, "conditions_due_at"), Kind.valueOf(row.getString("request_kind")),
                row.getObject("parent_claim_id", Long.class));
    }

    private Material material(ResultSet row) throws SQLException {
        return new Material(row.getLong("id"), row.getLong("uploader_id"), row.getObject("claim_id", Long.class),
                row.getString("object_key"), Format.valueOf(row.getString("file_type")), row.getInt("byte_size"),
                instant(row, "delete_after"), row.getBoolean("removed"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        LocalDateTime date = row.getObject(column, LocalDateTime.class);
        return date == null ? null : date.toInstant(ZoneOffset.UTC);
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new ClaimProblem(50001, "无法保存认领数据");
        }
    }

    private String seal(String clear, String context) {
        return Base64.getEncoder().encodeToString(cipher.seal(clear.getBytes(StandardCharsets.UTF_8), context));
    }

    private String open(String encrypted, String context) {
        return new String(cipher.open(Base64.getDecoder().decode(encrypted), context), StandardCharsets.UTF_8);
    }

    private void update(String sql, Object... parameters) {
        try (PreparedStatement statement = prepared(sql, parameters)) {
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw JdbcClaimDatabase.unavailable(failure);
        }
    }

    private <T> T one(String sql, Read<T> read, Object... parameters) {
        var rows = query(sql, read, parameters);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private <T> List<T> query(String sql, Read<T> read, Object... parameters) {
        try (PreparedStatement statement = prepared(sql, parameters); ResultSet result = statement.executeQuery()) {
            List<T> rows = new ArrayList<>();
            while (result.next()) {
                rows.add(read.apply(result));
            }
            return rows;
        } catch (SQLException failure) {
            throw JdbcClaimDatabase.unavailable(failure);
        }
    }

    private PreparedStatement prepared(String sql, Object[] parameters) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < parameters.length; i++) {
                Object parameter = parameters[i];
                if (parameter instanceof Instant time) {
                    parameter = LocalDateTime.ofInstant(time, ZoneOffset.UTC);
                } else if (parameter instanceof Enum<?> enumeration) {
                    parameter = enumeration.name();
                }
                statement.setObject(i + 1, parameter);
            }
            return statement;
        } catch (SQLException failure) {
            statement.close();
            throw failure;
        }
    }

    private interface Read<T> {
        T apply(ResultSet row) throws SQLException;
    }
}
