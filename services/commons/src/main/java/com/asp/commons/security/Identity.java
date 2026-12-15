package com.asp.commons.security;

import java.util.Set;

/** 来自认证域有效授权的当前身份，不携带凭据。 */
public record Identity(String accountId, String username, Set<String> permissions, String scholarId) {
    public Identity {
        permissions = Set.copyOf(permissions);
        permissions.forEach(Permission::fromCode);
    }
}
