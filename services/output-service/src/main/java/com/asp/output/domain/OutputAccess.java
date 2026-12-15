package com.asp.output.domain;

import com.asp.commons.security.Identity;
import java.util.Set;

/**
 * 成果对象权限：公开成果任何人可读；非公开成果仅署名学者、数据治理与认领审核角色可读。
 * 越权统一按契约返回 403，不泄露是否存在及其维护信息。
 */
public final class OutputAccess {

    private static final String DATA_GOVERN = "data:govern";
    private static final String CLAIM_REVIEW = "claim:review";

    private OutputAccess() {
    }

    public static boolean canRead(boolean publicVisible, Identity identity, Set<String> authorScholarIds) {
        if (publicVisible) {
            return true;
        }
        if (identity == null) {
            return false;
        }
        if (identity.scholarId() != null && authorScholarIds.contains(identity.scholarId())) {
            return true;
        }
        return identity.permissions().contains(DATA_GOVERN)
            || identity.permissions().contains(CLAIM_REVIEW);
    }
}
