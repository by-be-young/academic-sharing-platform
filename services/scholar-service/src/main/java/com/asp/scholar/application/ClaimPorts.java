package com.asp.scholar.application;

import com.asp.scholar.domain.ClaimRules.Queue;
import com.asp.scholar.domain.ClaimRules.Status;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import static com.asp.scholar.application.ClaimData.*;

/** 事务会话和私有存储端口，便于替换底层设施。 */
public final class ClaimPorts {
    private ClaimPorts() {}

    public interface Identity {
        Actor authenticate(String authorization);
    }

    public interface PrivateObjects {
        void put(String key, byte[] bytes);
        byte[] read(String key);
        void delete(String key);
        List<String> olderThan(Instant cutoff);
    }

    public interface Database {
        <T> T transact(Function<Session,T> work);
    }

    /** 将有效认领授权的变化同步到公开检索投影，并支持定时对账修复历史差异。 */
    public interface ClaimProjection {
        void scholarClaimState(long scholarId, boolean claimed);
        void reconcile();

        ClaimProjection NONE = new ClaimProjection() {
            @Override public void scholarClaimState(long scholarId, boolean claimed) {}
            @Override public void reconcile() {}
        };
    }

    public record Replay(String digest, int status, String location, String data, Instant expiresAt) {}

    public interface Session {
        void lockRequest(String scope);
        Replay replay(String scope);
        void remember(String scope, Replay replay);
        void lockAccount(long account);
        boolean lockScholar(long scholar);
        boolean hasAccountGrant(long account);
        boolean hasScholarGrant(long scholar);
        List<String> candidateTypes(long scholar, List<Long> selected);
        Claim claim(long id);
        Claim appeal(long id);
        Claim appealOf(long parent);
        List<Claim> appealPage(Long account, long offset, int limit);
        long countAppeals(Long account);
        List<Claim> appealReviewPage(Status status, long offset, int limit);
        long countAppealsForReview(Status status);
        void insertAppeal(Claim appeal, String reason, List<Long> evidence);
        String appealReason(long appeal);
        Claim activeClaim(long account, long scholar);
        Claim lastClaim(long account, long scholar);
        Claim nextInQueue(long scholar);
        List<Claim> page(Long account, long offset, int limit);
        long count(Long account);
        List<Long> expiredClaims(Instant now, Long account);
        void insertClaim(Claim claim, Snapshot snapshot, List<Long> selected);
        void updateClaim(long id, Status status, Queue queue);
        Snapshot snapshot(long claim);
        List<Long> selected(long claim);
        ReviewResult result(long claim);
        void recordReview(long reviewId, Claim claim, long reviewer, Review decision, Instant now);
        void grant(long grantId, Claim claim, Instant now);
        Material material(long id, boolean lock);
        List<Material> materials(long claim);
        void insertMaterial(Material material, Instant now);
        void bind(long material, long claim, Instant now);
        void removeFromList(long id);
        void retain(long claim, Instant deleteAfter);
        List<Long> expiredMaterials(Instant now);
        boolean hasObject(String key);
        void deleteMaterial(long id);
        void audit(long id, String trace, Long actor, String action, String objectType, long objectId,
                   Map<String,?> before, Map<String,?> after, Instant now);
        void event(String id, String trace, String type, long claim, long version, Map<String,?> data, Instant now);
        void pruneReplay(Instant now);
    }
}
