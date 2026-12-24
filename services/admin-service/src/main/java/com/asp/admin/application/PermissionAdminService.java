package com.asp.admin.application;

import static com.asp.admin.domain.AdminProblem.require;

import com.asp.admin.domain.Models.*;
import java.math.BigInteger;
import org.springframework.stereotype.Service;

/** 权限授予/撤销的应用事务；仅 permission:configure 可进入。 */
@Service
public class PermissionAdminService {
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    private final PermissionAdmin store;

    public PermissionAdminService(PermissionAdmin store) {
        this.store = store;
    }

    public PermissionReceipt change(Actor actor, String accountId, PermissionChange change, boolean grant,
                                    String trace) {
        return changeWithAudit(actor, accountId, change, grant, trace).receipt();
    }

    PermissionAdmin.Result changeWithAudit(Actor actor, String accountId, PermissionChange change,
                                            boolean grant, String trace) {
        actor.require(Permission.CONFIGURE);
        require(accountId != null && accountId.matches("[1-9][0-9]{0,19}")
                && new BigInteger(accountId).compareTo(MAX_ID) <= 0, 40001, "账号标识无效");
        require(!accountId.equals(actor.accountId()), 40301, "禁止自行授撤权限");
        require(change != null && change.permission() != null && change.reason() != null
                && !change.reason().isBlank(), 40001, "权限与原因必填");
        Permission permission = Permission.parse(change.permission());
        return store.change(actor.accountId(), accountId, permission.code, grant, change.reason().trim(), trace);
    }
}
