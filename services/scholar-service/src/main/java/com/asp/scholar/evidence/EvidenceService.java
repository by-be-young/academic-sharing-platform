package com.asp.scholar.evidence;

import com.asp.scholar.claim.DomainException;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 材料上传与绑定（SPEC-PORT-001 §2.2 I / 契约 uploadClaimEvidence）。
 *
 * <p>规则：仅 PDF/JPG/PNG（按魔数判定，不信文件名）；单件 ≤ 5,000,000 字节；
 * 绑定到同一申请时关联总量 ≤ 20,000,000 字节。超限 41301，格式不符 41501。
 */
public class EvidenceService {

    public static final long MAX_SINGLE_BYTES = 5_000_000L;
    public static final long MAX_TOTAL_BYTES = 20_000_000L;

    private final Map<String, Evidence> store = new LinkedHashMap<>();
    private final Map<String, String> refs = new LinkedHashMap<>();
    private final ObjectStorage storage;

    public EvidenceService() {
        this(new LocalObjectStorage(Path.of(System.getProperty("java.io.tmpdir"), "asp-evidence")));
    }

    public EvidenceService(ObjectStorage storage) {
        this.storage = storage;
    }

    public synchronized Evidence upload(String ownerAccountId, String fileName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw DomainException.badRequest("材料为空");
        }
        if (bytes.length > MAX_SINGLE_BYTES) {
            throw DomainException.tooLarge("单件材料超过 5000000 字节");
        }
        String type = detect(bytes);
        if (type == null) {
            throw DomainException.unsupportedType("仅支持 PDF/JPG/PNG");
        }
        String id = "evidence-" + UUID.randomUUID();
        Evidence e = new Evidence(id, ownerAccountId, type, bytes.length, Instant.now(), null);
        store.put(id, e);
        refs.put(id, storage.put(id, bytes));
        return e;
    }

    /** 绑定到申请时校验关联总量；超限抛 41301，且不写入绑定。 */
    public synchronized void bindAll(String claimId, List<String> evidenceIds) {
        if (evidenceIds == null || evidenceIds.isEmpty()) {
            return;
        }
        long total = 0;
        for (String id : evidenceIds) {
            Evidence e = store.get(id);
            if (e == null) {
                throw DomainException.badRequest("材料不存在: " + id);
            }
            total += e.bytes();
        }
        if (total > MAX_TOTAL_BYTES) {
            throw DomainException.tooLarge("申请关联材料总量超过 20000000 字节");
        }
        for (String id : evidenceIds) {
            Evidence e = store.get(id);
            store.put(id, new Evidence(e.id(), e.ownerAccountId(), e.contentType(), e.bytes(),
                    e.createdAt(), claimId));
        }
    }

    public synchronized List<Evidence> ofClaim(String claimId) {
        List<Evidence> out = new ArrayList<>();
        store.values().stream().filter(e -> claimId.equals(e.boundClaimId())).forEach(out::add);
        return out;
    }

    public synchronized Evidence get(String id) {
        return store.get(id);
    }

    public synchronized byte[] read(String id, String requesterAccountId) {
        Evidence e = store.get(id);
        if (e == null) {
            throw DomainException.badRequest("材料不存在: " + id);
        }
        if (!e.ownerAccountId().equals(requesterAccountId) && !e.isBound()) {
            throw DomainException.selfReview();
        }
        return storage.get(refs.get(id));
    }

    /** 按魔数判定真实类型，避免仅凭扩展名或 Content-Type 放行。 */
    static String detect(byte[] b) {
        if (b.length >= 4 && b[0] == 0x25 && b[1] == 0x50 && b[2] == 0x44 && b[3] == 0x46) {
            return "application/pdf";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        return null;
    }
}
