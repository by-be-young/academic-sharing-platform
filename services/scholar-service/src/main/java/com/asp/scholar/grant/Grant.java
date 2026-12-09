package com.asp.scholar.grant;

import java.time.Instant;

/** 门户资格：一个账号至多一个有效资格（SPEC-PORT-001 §2.2 P）。 */
public record Grant(String id, String accountId, String scholarId, Instant grantedAt) {
}
