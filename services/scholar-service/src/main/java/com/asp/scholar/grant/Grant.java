package com.asp.scholar.grant;

import java.time.Instant;

/** 门户授权（表 clm_portal_grant）。 */
public record Grant(String id, String claimId, String accountId, String scholarId,
                    Instant grantedAt, Instant revokedAt) {

    public boolean active() {
        return revokedAt == null;
    }
}
