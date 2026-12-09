package com.asp.scholar.evidence;

import java.time.Instant;

/** 材料引用（契约 Evidence）：不含内容与公开地址。 */
public record Evidence(
        String id,
        String ownerAccountId,
        String contentType,
        long bytes,
        Instant createdAt,
        String boundClaimId) {

    public boolean isBound() {
        return boundClaimId != null;
    }
}
