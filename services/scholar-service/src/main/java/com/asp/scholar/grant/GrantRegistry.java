package com.asp.scholar.grant;

import com.asp.scholar.claim.DomainException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 资格授予与基数约束（一个账号至多一个有效学者资格）。
 *
 * <p>授予方法为临界区：并发竞争时只有一个线程能写入，其余抛 409，避免双资格。
 */
public class GrantRegistry {

    private final Map<String, Grant> byAccount = new LinkedHashMap<>();

    public synchronized Grant grant(String accountId, String scholarId) {
        if (byAccount.containsKey(accountId)) {
            throw DomainException.conflict("该账号已有有效门户资格");
        }
        Grant g = new Grant("grant-" + UUID.randomUUID(), accountId, scholarId, Instant.now());
        byAccount.put(accountId, g);
        return g;
    }

    public synchronized Grant find(String accountId) {
        return byAccount.get(accountId);
    }

    public synchronized boolean has(String accountId) {
        return byAccount.containsKey(accountId);
    }

    public synchronized void revoke(String accountId) {
        byAccount.remove(accountId);
    }
}
