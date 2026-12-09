package com.asp.scholar.grant;

import com.asp.scholar.claim.DomainException;
import com.asp.scholar.repo.GrantRepository;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.UUID;

/**
 * 资格授予与基数约束（一个账号至多一个有效学者资格）。
 *
 * <p>持久化实现：唯一性由数据库唯一约束 uk_grant_account 保证，冲突转 409；
 * 这样多实例部署下也不会出现双资格。
 */
public class GrantRegistry {

    private final GrantRepository repository;

    public GrantRegistry(GrantRepository repository) {
        this.repository = repository;
    }

    public Grant grant(String accountId, String scholarId) {
        Grant g = new Grant("grant-" + UUID.randomUUID(), accountId, scholarId, Instant.now());
        try {
            return repository.insert(g);
        } catch (DuplicateKeyException e) {
            throw DomainException.conflict("该账号已有有效门户资格");
        }
    }

    public Grant find(String accountId) {
        return repository.findByAccount(accountId).orElse(null);
    }

    public boolean has(String accountId) {
        return repository.exists(accountId);
    }

    public void revoke(String accountId) {
        repository.delete(accountId);
    }
}
