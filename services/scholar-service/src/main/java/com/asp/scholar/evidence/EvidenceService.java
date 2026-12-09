package com.asp.scholar.evidence;

import com.asp.scholar.claim.DomainException;
import com.asp.scholar.repo.EvidenceRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 材料上传与绑定（SPEC-PORT-001 §2.2 I / 契约 uploadClaimEvidence）。
 *
 * <p>元数据表 clm_claim_material，内容由 {@link ObjectStorage} 受控保存；
 * 单件 ≤ 5,000,000 字节；同申请关联总量 ≤ 20,000,000 字节。
 */
public class EvidenceService {

    public static final long MAX_SINGLE_BYTES = 5_000_000L;
    public static final long MAX_TOTAL_BYTES = 20_000_000L;

    private final EvidenceRepository repository;
    private final ObjectStorage storage;

    public EvidenceService(EvidenceRepository repository, ObjectStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    public Evidence upload(String ownerAccountId, String fileName, byte[] bytes) {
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
        String ref = storage.put(id, bytes);
        repository.insert(e, ref);
        return e;
    }

    /** 绑定到申请时校验关联总量；超限抛 41301，且不写入绑定。 */
    public void bindAll(String claimId, List<String> evidenceIds) {
        if (evidenceIds == null || evidenceIds.isEmpty()) {
            return;
        }
        long total = repository.sumBytes(evidenceIds);
        if (total > MAX_TOTAL_BYTES) {
            throw DomainException.tooLarge("申请关联材料总量超过 20000000 字节");
        }
        repository.bind(claimId, evidenceIds);
    }

    public List<Evidence> ofClaim(String claimId) {
        return new ArrayList<>(repository.findByClaim(claimId));
    }

    public Evidence get(String id) {
        return repository.findById(id).orElse(null);
    }

    public byte[] read(String id, String requesterAccountId) {
        Evidence e = get(id);
        if (e == null) {
            throw DomainException.badRequest("材料不存在: " + id);
        }
        if (!e.ownerAccountId().equals(requesterAccountId) && !e.isBound()) {
            throw DomainException.selfReview();
        }
        return storage.get(repository.storageRef(id));
    }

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
