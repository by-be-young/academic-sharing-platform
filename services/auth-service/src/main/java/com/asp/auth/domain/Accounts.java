package com.asp.auth.domain;

import com.asp.commons.security.Identity;
import java.util.Optional;

/** 认证域账号与授权读取端口。 */
public interface Accounts {
    record Account(String id, String username, String passwordHash, boolean active, long tokenVersion) {
        @Override public String toString() { return "Account[redacted]"; }
    }
    Optional<Account> byUsername(String username);
    Optional<Account> byId(String id);
    /** 写入新账号；用户名已存在时返回 empty，并发由 uk_user_username 唯一索引兜底。 */
    Optional<Account> create(String username, String passwordHash);
    Identity identity(Account account);
    void audit(String traceId, String accountId, String action, String result);
}
