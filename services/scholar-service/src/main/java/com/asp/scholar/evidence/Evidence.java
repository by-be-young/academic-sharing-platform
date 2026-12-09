package com.asp.scholar.evidence;

import java.time.Instant;

/** 材料元数据（表 clm_claim_material）：不含内容，object_key 为受控存储键。 */
public record Evidence(
        String id,
        String uploaderId,
        String fileType,
        long byteSize,
        Instant createdAt,
        String claimId,
        Instant boundAt) {

    public boolean isBound() {
        return claimId != null;
    }
}
