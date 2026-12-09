package com.asp.scholar.evidence;

import com.asp.scholar.claim.DomainException;
import com.asp.scholar.repo.EvidenceRepository;
import com.asp.scholar.util.Ids;

import java.time.Instant;
import java.util.List;

/**
 * 材料上传与绑定（SPEC-PORT-001 §2.2 I / 契约 uploadClaimEvidence）。
 *
 * <p>表 clm_claim_material：file_type 限 pdf/jpg/png，byte_size ≤ 5,000,000；
 * 同一申请累计 ≤ 20,000,000 字节。内容落受控对象存储，库里只存 object_key。
 */
public class EvidenceService {

    public static final long MAX_SINGLE_BYTES = 5_000_000L;
    public static final long MAX_TOTAL_BYTES = 20_000_000L;
    private static final long UNBOUND_TTL_HOURS = 24L;

    private final EvidenceRepository repository;
    private final ObjectStorage storage;

    public EvidenceService(EvidenceRepository repository, ObjectStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    public Evidence upload(String uploaderId, String fileName, byte[] bytes) {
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
        String id = String.valueOf(Ids.next());
        String objectKey = storage.put(id, bytes);
        Evidence e = new Evidence(id, uploaderId, type, bytes.length, Instant.now(), null, null);
        repository.insert(e, objectKey, Instant.now().plusSeconds(UNBOUND_TTL_HOURS * 3600));
        return e;
    }

    public void bindAll(String claimId, List<String> evidenceIds) {
        if (evidenceIds == null || evidenceIds.isEmpty()) {
            return;
        }
        long total = repository.sumBytes(evidenceIds);
        if (total > MAX_TOTAL_BYTES) {
            throw DomainException.tooLarge("申请关联材料总量超过 20000000 字节");
        }
        repository.bind(claimId, evidenceIds, Instant.now());
    }

    public List<Evidence> ofClaim(String claimId) {
        return repository.findByClaim(claimId);
    }

    public Evidence get(String id) {
        return repository.findById(id).orElse(null);
    }

    public byte[] read(String id, String requesterAccountId) {
        Evidence e = get(id);
        if (e == null) {
            throw DomainException.badRequest("材料不存在: " + id);
        }
        if (!e.uploaderId().equals(requesterAccountId) && !e.isBound()) {
            throw DomainException.selfReview();
        }
        return storage.get(repository.objectKey(id));
    }

    static String detect(byte[] b) {
        if (b.length >= 4 && b[0] == 0x25 && b[1] == 0x50 && b[2] == 0x44 && b[3] == 0x46) {
            return "pdf";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "png";
        }
        return null;
    }
}
