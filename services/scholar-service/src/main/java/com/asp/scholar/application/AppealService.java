package com.asp.scholar.application;

import com.asp.scholar.domain.ClaimProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static com.asp.scholar.application.ClaimData.*;
import static com.asp.scholar.application.ClaimPorts.*;
import static com.asp.scholar.domain.ClaimProblem.require;
import static com.asp.scholar.domain.ClaimRules.*;

/**
 * 申诉：clm_claim_request 中 request_kind='appeal' 的记录，parent_claim_id 指向原申请。
 * 仅已驳回或已超期的本人申请可申诉，每份申请至多一次。
 */
public final class AppealService {
    private static final String APPEAL_PATH = "/api/v1/claim-appeals/";
    private static final Logger LOG = LoggerFactory.getLogger(AppealService.class);

    private final Database database;
    private final ObjectMapper json;
    private final Clock clock;
    private final ClaimProjection projection;

    public AppealService(Database database, ObjectMapper json, Clock clock) {
        this(database, json, clock, ClaimProjection.NONE);
    }

    public AppealService(Database database, ObjectMapper json, Clock clock, ClaimProjection projection) {
        this.database = database;
        this.json = json;
        this.clock = clock;
        this.projection = projection;
    }

    public record Reply(int status, String location, com.fasterxml.jackson.databind.JsonNode data) {}

    public Reply request(Actor actor, long claimId, Appeal request, String trace) {
        return database.transact(db -> {
            Claim parent = db.claim(claimId);
            require(parent != null, 40401, "认领申请不存在");
            require(parent.account() == actor.id(), 40301, "无权访问该申请");
            require(parent.status() == Status.rejected || parent.status() == Status.expired, 40904,
                    "只有已驳回或已超期的申请可以申诉");
            checkVersion(request.version(), parent.version());
            require(request.reason() != null && !request.reason().isBlank(), 42201, "申诉必须给出理由");
            require(request.evidenceIds() != null && !request.evidenceIds().isEmpty(), 42201, "申诉至少需要一份材料");
            require(db.appealOf(claimId) == null, 40904, "该申请已提交过申诉，不能重复申诉");

            Instant now = now();
            List<Material> materials = checked(db, actor.id(), request.evidenceIds(), now);
            var appeal = new Claim(id(), actor.id(), parent.scholar(), null, Status.pending_review, Queue.normal,
                    1, now, null, Kind.appeal, parent.id());
            db.insertAppeal(appeal, request.reason(), request.evidenceIds());
            bind(db, appeal.id(), materials, now);
            audit(db, trace, actor.id(), "claim.appeal.submitted", appeal.id(), null, state(appeal), now);
            event(db, trace, "claim.appealed", appeal, Map.of("parentClaimId", Long.toString(parent.id())), now);
            return new Reply(201, APPEAL_PATH + appeal.id(), json.valueToTree(view(db, appeal)));
        });
    }

    public Reply review(Actor actor, long appealId, Review request, String trace) {
        require(actor.canReview(), 40301, "缺少认领审核权限");
        long[] grantedScholar = {0L};
        Reply reply = database.transact(db -> {
            Claim appeal = db.appeal(appealId);
            require(appeal != null, 40401, "申诉不存在");
            if (request.decision() == Decision.approve) {
                db.lockAccount(appeal.account());
            }
            checkReview(actor.id() == appeal.account(), appeal.status(), request.version(), appeal.version(),
                    appeal.queue(), request.decision(), request.checkClear(), request.checkValid(),
                    request.checkConsistent());
            Instant now = now();
            if (request.decision() == Decision.approve) {
                require(!db.hasAccountGrant(appeal.account()), 40905, "账号已持有有效门户资格");
                require(!db.hasScholarGrant(appeal.scholar()), 40904, "目标门户已有有效资格");
                db.grant(id(), appeal, now);
                grantedScholar[0] = appeal.scholar();
                audit(db, trace, actor.id(), "claim.appeal.approved", appeal.id(), null,
                        Map.of("claimId", Long.toString(appeal.id())), now);
            }
            db.recordReview(id(), appeal, actor.id(), request, now);
            db.updateClaim(appealId, request.decision().outcome(), Queue.normal);
            db.retain(appealId, now.plus(RETENTION_PERIOD));
            Claim updated = db.appeal(appealId);
            audit(db, trace, actor.id(), "claim.appeal.reviewed", appealId, state(appeal), state(updated), now);
            event(db, trace, "claim.appeal.reviewed", updated,
                    Map.of("decision", request.decision().name()), now);
            return new Reply(200, null, json.valueToTree(view(db, updated)));
        });
        if (grantedScholar[0] != 0L) {
            try {
                projection.scholarClaimState(grantedScholar[0], true);
            } catch (RuntimeException failure) {
                LOG.warn("申诉通过后的认领状态投影同步失败 appealId={} scholarId={}", appealId, grantedScholar[0]);
            }
        }
        return reply;
    }

    public AppealPage mine(Actor actor, int page, int size) {
        return database.transact(db -> new AppealPage(
                db.appealPage(actor.id(), (long) (page - 1) * size, size).stream()
                        .map(appeal -> view(db, appeal)).toList(),
                db.countAppeals(actor.id()), page, size));
    }

    public AppealPage queue(Actor actor, Status status, int page, int size) {
        require(actor.canReview(), 40301, "缺少认领审核权限");
        return database.transact(db -> new AppealPage(
                db.appealReviewPage(status, (long) (page - 1) * size, size).stream()
                        .map(appeal -> view(db, appeal)).toList(),
                db.countAppealsForReview(status), page, size));
    }

    private AppealView view(Session db, Claim appeal) {
        List<String> evidence = db.materials(appeal.id()).stream()
                .map(material -> Long.toString(material.id())).toList();
        ReviewResult result = appeal.status() == Status.approved || appeal.status() == Status.rejected
                ? db.result(appeal.id()) : null;
        return new AppealView(Long.toString(appeal.id()),
                Long.toString(appeal.parent() == null ? appeal.id() : appeal.parent()), appeal.status(),
                db.appealReason(appeal.id()), evidence, appeal.version(), appeal.submittedAt(),
                result == null ? null : result.reason());
    }

    private static List<Material> checked(Session db, long actor, List<Long> ids, Instant now) {
        List<Material> materials = new ArrayList<>();
        long total = 0;
        for (long id : ids.stream().distinct().sorted().toList()) {
            Material material = db.material(id, true);
            require(material != null, 42201, "所选材料不存在");
            require(material.uploader() == actor, 40301, "所选材料不属于当前申请人");
            require(!material.removed() && (material.deleteAfter() == null || now.isBefore(material.deleteAfter()))
                    && material.claim() == null, 42201, "所选材料已绑定其他申请、已移除或已到期");
            total += material.bytes();
            require(total <= MAX_CLAIM_BYTES, 41301, "申诉材料累计不得超过 20000000 字节");
            materials.add(material);
        }
        return materials;
    }

    private static void bind(Session db, long appeal, List<Material> materials, Instant now) {
        for (Material material : materials) {
            db.bind(material.id(), appeal, now);
        }
    }

    private static Map<String,?> state(Claim claim) {
        return Map.of("status", claim.status(), "queueState", claim.queue(), "version", claim.version());
    }

    private static void audit(Session db, String trace, Long actor, String action, long objectId,
                              Map<String,?> before, Map<String,?> after, Instant now) {
        db.audit(id(), trace, actor, action, "claim", objectId, before, after, now);
    }

    private static void event(Session db, String trace, String type, Claim claim, Map<String,?> fields, Instant now) {
        var payload = new java.util.HashMap<String,Object>(fields);
        payload.put("claimId", Long.toString(claim.id()));
        payload.put("scholarId", Long.toString(claim.scholar()));
        payload.put("claimVersion", claim.version());
        db.event(UUID.randomUUID().toString(), trace, type, claim.id(), claim.version(), payload, now);
    }

    private static long id() {
        return ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}