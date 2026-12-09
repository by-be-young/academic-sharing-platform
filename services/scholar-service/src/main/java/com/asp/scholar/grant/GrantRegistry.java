package com.asp.scholar.grant;

import com.asp.scholar.claim.DomainException;
import com.asp.scholar.repo.GrantRepository;

/**
 * 资格授予（表 clm_portal_grant）：一个账号至多一个未撤销授权；
 * 生效性以 revoked_at IS NULL 表达，撤销即回滚。
 */
public class GrantRegistry {

    private final GrantRepository repository;

    public GrantRegistry(GrantRepository repository) {
        this.repository = repository;
    }

    public Grant grant(String claimId, String accountId, String scholarId) {
        if (repository.exists(accountId)) {
            throw DomainException.conflict("该账号已有有效门户资格");
        }
        try {
            return repository.insert(claimId, accountId, scholarId);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            // 并发竞争：唯一索引（account_id + 有效标记）兜底
            throw DomainException.conflict("该账号已有有效门户资格");
        }
    }

    public Grant find(String accountId) {
        return repository.findActive(accountId).orElse(null);
    }

    public boolean has(String accountId) {
        return repository.exists(accountId);
    }

    public void revoke(String accountId) {
        repository.revoke(accountId);
    }
}
