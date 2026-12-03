package com.asp.commons.security;

import java.util.List;
import java.util.Set;

/** 认证服务返回的实时身份。角色供内部使用，公开接口只返回契约定义的字段。 */
public record Caller(String accountId, String username, Set<Permission> permissions,
                     String scholarId, List<String> roles) {
    public Identity identity() {
        return new Identity(accountId, username, permissions, scholarId);
    }

    public record Identity(String accountId, String username, Set<Permission> permissions, String scholarId) {}
}
