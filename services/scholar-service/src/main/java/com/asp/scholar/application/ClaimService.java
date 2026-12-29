package com.asp.scholar.application;

import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ClaimRules;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import static com.asp.scholar.application.ClaimData.*;
import static com.asp.scholar.application.ClaimPorts.*;
import static com.asp.scholar.domain.ClaimProblem.require;
import static com.asp.scholar.domain.ClaimRules.*;

/** 在同一事务内处理认领、证据关系、审核、授权与审计。 */
public final class ClaimService {
    private static final SecureRandom IDS = new SecureRandom();
    private static final Logger LOG = LoggerFactory.getLogger(ClaimService.class);
    private static final String CLAIM_PATH = "/api/v1/claims/";
    private static final String MATERIAL_PATH = "/api/v1/claim-evidence/";

    private final Database database;
    private final PrivateObjects objects;
    private final ObjectMapper json;
    private final Clock clock;
    private final ClaimProjection projection;

    public ClaimService(Database database, PrivateObjects objects, ObjectMapper json, Clock clock) {
        this(database, objects, json, clock, ClaimProjection.NONE);
    }

    public ClaimService(Database database, PrivateObjects objects, ObjectMapper json, Clock clock,
                        ClaimProjection projection) {
        this.database = database;
        this.objects = objects;
        this.json = json;
        this.clock = clock;
        this.projection = projection;
    }

    public record Reply(int status, String location, JsonNode data) {}

    public Reply upload(Actor actor, String key, byte[] bytes, String trace) {
        Format format = Format.detect(bytes);
        return database.transact(db -> once(db, actor, "upload", key, digest(bytes), () -> {
            Instant now = now();
            var material = new Material(id(), actor.id(), null, UUID.randomUUID().toString(), format,
                    bytes.length, now.plus(UPLOAD_PERIOD), false);
            db.insertMaterial(material, now);
            db.audit(id(), trace, actor.id(), "claim.evidence.uploaded", "claim_evidence", material.id(),
                    null, Map.of("sizeBytes", bytes.length, "mediaType", format.mediaType), now);
            objects.put(material.key(), bytes);
            return new Reply(201, MATERIAL_PATH + material.id(), json.valueToTree(material.evidence()));
        }));
    }

    public Reply submit(Actor actor, String key, Submit request, String trace) {
        return database.transact(db -> once(db, actor, "submit", key, digest(request), () -> {
            db.lockAccount(actor.id());
            checkScholar(db, request.scholarId());
            Instant now = now();
            if (request.previousApplicationId() != null) {
                Claim previous = find(db, request.previousApplicationId());
                owner(actor, previous);
                require(previous.status() == Status.rejected && previous.scholar() == request.scholarId(),
                        42201, "前次申请须为同一门户已驳回的本人申请");
            }
            Claim existing = db.activeClaim(actor.id(), request.scholarId());
            if (existing != null && existing.status() == Status.pending_conditions && !now.isBefore(existing.dueAt())) {
                expire(db, existing, now);
                existing = null;
            }
            if (existing == null || existing.status() != Status.approved) {
                checkAccountGrant(db, actor.id());
            }
            if (existing != null) {
                return response(200, null, summary(db, existing));
            }
            require(!db.hasScholarGrant(request.scholarId()), 40904, "目标门户已有有效资格");
            if (request.previousApplicationId() == null) {
                Claim last = db.lastClaim(actor.id(), request.scholarId());
                require(last == null || last.status() != Status.rejected, 42201, "驳回后重提须关联前次申请");
            }

            List<String> types = db.candidateTypes(request.scholarId(), request.selectedOutputIds());
            require(types.size() == request.selectedOutputIds().size(), 42201, "所选成果须属于目标学者");
            List<Material> materials = checkedMaterials(db, actor.id(), null, request.evidenceIds(), now);
            Status status = afterVerification(!materials.isEmpty());
            var claim = new Claim(id(), actor.id(), request.scholarId(), request.previousApplicationId(),
                    status, queueFor(db, request.scholarId(), status), 1, now,
                    status == Status.pending_conditions ? now.plus(CONDITIONS_PERIOD) : null);
            db.insertClaim(claim, request.snapshot(), request.selectedOutputIds());
            bindMaterials(db, claim.id(), materials, now);
            audit(db, trace, actor.id(), "claim.submitted", claim.id(), null, state(claim), now);
            if (!types.isEmpty() && types.stream().distinct().count() == 1) {
                event(db, trace, "claim.submitted", claim, Map.of("evidenceType", types.getFirst()), now);
            }
            return response(201, CLAIM_PATH + claim.id(), summary(db, claim));
        }));
    }

    public Reply supplement(Actor actor, String key, long claimId, Supplement request, String trace) {
        return database.transact(db -> once(db, actor, "supplement", key, digest(List.of(claimId, request)), () -> {
            Claim claim = lockClaim(db, claimId);
            owner(actor, claim);
            Instant now = now();
            checkSupplement(claim.status(), request.version(), claim.version());
            require(now.isBefore(claim.dueAt()), 40904, "申请已超过补件期限");

            List<Material> materials = checkedMaterials(db, actor.id(), claimId, request.evidenceIds(), now);
            var selected = new HashSet<>(request.evidenceIds());
            for (var current : db.materials(claimId)) {
                if (!selected.contains(current.id())) {
                    db.removeFromList(current.id());
                }
            }
            bindMaterials(db, claimId, materials, now);
            Status status = afterVerification(!materials.isEmpty());
            db.updateClaim(claimId, status, queueFor(db, claim.scholar(), status));
            Claim updated = find(db, claimId);
            audit(db, trace, actor.id(), "claim.supplemented", claimId, state(claim), state(updated), now);
            return response(200, null, summary(db, updated));
        }));
    }

    public Summary review(Actor actor, long claimId, Review request, String trace) {
        reviewer(actor);
        Summary reviewed = database.transact(db -> {
            Claim original = find(db, claimId);
            if (request.decision() == Decision.approve) {
                db.lockAccount(original.account());
            }
            Claim claim = lockClaim(db, claimId);
            checkReview(actor.id() == claim.account(), claim.status(), request.version(), claim.version(),
                    claim.queue(), request.decision(), request.checkClear(), request.checkValid(), request.checkConsistent());
            Instant now = now();
            long grantId = 0;
            if (request.decision() == Decision.approve) {
                checkAccountGrant(db, claim.account());
                require(!db.hasScholarGrant(claim.scholar()), 40904, "目标门户已有有效资格");
                grantId = id();
                db.grant(grantId, claim, now);
            }
            long reviewId = id();
            db.recordReview(reviewId, claim, actor.id(), request, now);
            db.updateClaim(claimId, request.decision().outcome(), Queue.normal);
            db.retain(claimId, now.plus(RETENTION_PERIOD));
            Claim updated = find(db, claimId);
            audit(db, trace, actor.id(), "claim.reviewed", claimId, state(claim), state(updated), now);
            event(db, trace, "claim.reviewed", updated,
                    Map.of("decision", request.decision().name(), "reviewId", Long.toString(reviewId)), now);

            if (request.decision() == Decision.approve) {
                db.audit(id(), trace, actor.id(), "claim.approved", "portal_grant", grantId, null,
                        Map.of("claimId", Long.toString(claimId), "scholarId", Long.toString(claim.scholar())), now);
                // 成果勾选只作佐证，认领审核不创建署名绑定。
                event(db, trace, "claim.approved", updated,
                        Map.of("grantId", Long.toString(grantId), "boundOutputIds", List.of()), now);
            } else if (!db.hasScholarGrant(claim.scholar())) {
                Claim next = db.nextInQueue(claim.scholar());
                if (next != null && next.queue() == Queue.held) {
                    db.updateClaim(next.id(), next.status(), Queue.normal);
                    audit(db, trace, actor.id(), "claim.queue.promoted", next.id(), state(next),
                            state(find(db, next.id())), now);
                }
            }
            return summary(db, updated);
        });
        if (request.decision() == Decision.approve) {
            syncClaimProjection(claimId, reviewed.scholarId());
        }
        return reviewed;
    }

    /** 投影同步失败不回滚已提交的认领事务，由维护任务按有效授权对账修复。 */
    private void syncClaimProjection(long claimId, String scholarId) {
        try {
            projection.scholarClaimState(Long.parseLong(scholarId), true);
        } catch (RuntimeException failure) {
            LOG.warn("认领状态投影同步失败 claimId={} scholarId={}", claimId, scholarId);
        }
    }

    public Page page(Actor actor, boolean forReview, int page, int size) {
        if (forReview) {
            reviewer(actor);
        } else {
            expireDueClaims(actor.id());
        }
        Long account = forReview ? null : actor.id();
        return database.transact(db -> new Page(
                db.page(account, (long) (page - 1) * size, size).stream().map(c -> summary(db, c)).toList(),
                db.count(account), page, size));
    }

    public ObjectNode detail(Actor actor, long claimId, boolean forReview) {
        if (forReview) {
            reviewer(actor);
        }
        return database.transact(db -> {
            Claim claim = find(db, claimId);
            if (!forReview) {
                owner(actor, claim);
            }
            if (claim.status() == Status.pending_conditions && !now().isBefore(claim.dueAt())) {
                claim = lockClaim(db, claimId);
                expire(db, claim, now());
                claim = find(db, claimId);
            }
            ObjectNode detail = json.valueToTree(summary(db, claim));
            Snapshot snapshot = db.snapshot(claimId);
            require(snapshot != null, 50001, "申请快照缺失");
            detail.setAll((ObjectNode) json.valueToTree(snapshot));
            detail.put("applicantId", Long.toString(claim.account()));
            detail.put("previousApplicationId", claim.previous() == null ? null : claim.previous().toString());
            detail.set("selectedOutputIds", json.valueToTree(db.selected(claimId).stream().map(Object::toString).toList()));
            detail.set("evidence", json.valueToTree(db.materials(claimId).stream()
                    .filter(material -> live(material, now())).map(Material::evidence).toList()));
            return detail;
        });
    }

    public Download download(Actor actor, long id) {
        return database.transact(db -> {
            Material material = db.material(id, true);
            require(material != null, 40401, "材料不存在");
            if (material.claim() == null) {
                require(actor.id() == material.uploader(), 40301, "无权读取材料");
            } else {
                Claim claim = find(db, material.claim());
                require(actor.id() == claim.account() || actor.canReview(), 40301, "无权读取材料");
            }
            require(!material.removed() && live(material, now()), 40401, "材料已到期或移除");
            return new Download(material.format(), objects.read(material.key()));
        });
    }

    /** 分批终结到期申请，材料保留时钟以实际终结时点为准。 */
    public void expireDueClaims() {
        expireDueClaims(null);
    }

    private void expireDueClaims(Long account) {
        Instant now = now();
        List<Long> expired = database.transact(db -> db.expiredClaims(now, account));
        for (Long id : expired) {
            database.transact(db -> {
                expire(db, lockClaim(db, id), now);
                return null;
            });
        }
    }

    public void prunePrivateData() {
        Instant now = now();
        for (Long id : database.transact(db -> db.expiredMaterials(now))) {
            database.transact(db -> {
                Material material = db.material(id, true);
                if (material != null && !live(material, now)) {
                    objects.delete(material.key());
                    db.deleteMaterial(id);
                }
                return null;
            });
        }
        // 仅收集已超过最长请求处理窗口且从未提交元数据的文件。
        for (String key : objects.olderThan(now.minus(UPLOAD_PERIOD))) {
            if (!database.transact(db -> db.hasObject(key))) {
                objects.delete(key);
            }
        }
        database.transact(db -> {
            db.pruneReplay(now);
            return null;
        });
    }

    private void expire(Session db, Claim claim, Instant now) {
        if (claim.status() == Status.pending_conditions && !now.isBefore(claim.dueAt())) {
            db.updateClaim(claim.id(), Status.expired, Queue.normal);
            db.retain(claim.id(), now.plus(RETENTION_PERIOD));
            audit(db, UUID.randomUUID().toString(), null, "claim.expired", claim.id(),
                    state(claim), state(find(db, claim.id())), now);
        }
    }

    private Queue queueFor(Session db, long scholar, Status status) {
        return status == Status.pending_review && (db.nextInQueue(scholar) != null || db.hasScholarGrant(scholar))
                ? Queue.held : Queue.normal;
    }

    private List<Material> checkedMaterials(Session db, long actor, Long claim, List<Long> ids, Instant now) {
        List<Material> materials = new ArrayList<>();
        long total = 0;
        // 统一行锁顺序，两个不同门户的申请也不能交叉占用同一批材料。
        for (long id : ids.stream().distinct().sorted().toList()) {
            Material material = db.material(id, true);
            require(material != null, 42201, "所选材料不存在");
            require(material.uploader() == actor, 40301, "所选材料不属于当前申请人");
            require(!material.removed() && live(material, now)
                    && (material.claim() == null || Objects.equals(material.claim(), claim)),
                    42201, "所选材料已绑定其他申请、已移除或已到期");
            total += material.bytes();
            require(total <= MAX_CLAIM_BYTES, 41301, "申请材料累计不得超过 20000000 字节");
            materials.add(material);
        }
        return materials;
    }

    private static void bindMaterials(Session db, long id, List<Material> materials, Instant now) {
        for (Material material : materials) {
            if (material.claim() == null) {
                db.bind(material.id(), id, now);
            }
        }
    }

    private static boolean live(Material material, Instant now) {
        return material.deleteAfter() == null || now.isBefore(material.deleteAfter());
    }

    private static void owner(Actor actor, Claim claim) {
        require(actor.id() == claim.account(), 40301, "无权访问该申请");
    }

    private static void reviewer(Actor actor) {
        require(actor.canReview(), 40301, "缺少认领审核权限");
    }

    private static void checkScholar(Session db, long scholar) {
        require(db.lockScholar(scholar), 40401, "目标学者不存在");
    }

    private static void checkAccountGrant(Session db, long account) {
        require(!db.hasAccountGrant(account), 40905, "账号已持有有效门户资格");
    }

    private static Claim find(Session db, long id) {
        Claim claim = db.claim(id);
        require(claim != null, 40401, "认领申请不存在");
        return claim;
    }

    private static Claim lockClaim(Session db, long id) {
        Claim existing = find(db, id);
        checkScholar(db, existing.scholar());
        return find(db, id);
    }

    private static Summary summary(Session db, Claim claim) {
        ReviewResult review = claim.status() == Status.approved || claim.status() == Status.rejected
                ? db.result(claim.id()) : null;
        return new Summary(Long.toString(claim.id()), Long.toString(claim.scholar()), claim.status(), claim.queue(),
                ClaimRules.missing(claim.status()), review == null ? null : review.reason(),
                claim.version(), claim.submittedAt(), review == null ? null : review.at());
    }

    private Reply response(int status, String location, Summary summary) {
        return new Reply(status, location, json.valueToTree(summary));
    }

    private Reply once(Session db, Actor actor, String operation, String key, String digest, Supplier<Reply> work) {
        require(key != null && !key.isBlank(), 40001, "请提供 Idempotency-Key");
        String scope = digest(List.of(actor.id(), operation, key));
        db.lockRequest(scope);
        Replay original = db.replay(scope);
        if (original != null && now().isBefore(original.expiresAt())) {
            require(original.digest().equals(digest), 40902, "同一幂等键的请求内容不同");
            try {
                return new Reply(original.status(), original.location(), json.readTree(original.data()));
            } catch (JsonProcessingException corrupt) {
                throw new ClaimProblem(50001, "无法读取首次提交结果");
            }
        }
        Reply response = work.get();
        db.remember(scope, new Replay(digest, response.status(), response.location(),
                response.data().toString(), now().plus(UPLOAD_PERIOD)));
        return response;
    }

    private static Map<String,?> state(Claim claim) {
        return Map.of("status", claim.status(), "queueState", claim.queue(), "version", claim.version());
    }

    private static void audit(Session db, String trace, Long actor, String action, long claim,
                              Map<String,?> before, Map<String,?> after, Instant now) {
        db.audit(id(), trace, actor, action, "claim", claim, before, after, now);
    }

    private static void event(Session db, String trace, String type, Claim claim, Map<String,?> fields, Instant now) {
        var payload = new java.util.HashMap<String,Object>(fields);
        payload.put("claimId", Long.toString(claim.id()));
        payload.put("scholarId", Long.toString(claim.scholar()));
        payload.put("claimVersion", claim.version());
        db.event(UUID.randomUUID().toString(), trace, type, claim.id(), claim.version(), payload, now);
    }

    private String digest(Object data) {
        try {
            return digest(json.writeValueAsString(data).getBytes(StandardCharsets.UTF_8));
        } catch (JsonProcessingException invalid) {
            throw new ClaimProblem(50001, "无法处理请求");
        }
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static long id() {
        return IDS.nextLong(1, Long.MAX_VALUE);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
