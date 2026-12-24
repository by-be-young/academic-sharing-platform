package com.asp.admin.application;

import com.asp.admin.domain.Models.PermissionReceipt;

/** 账号权限配置端口；实现方须在单事务内完成角色映射、审计和失败回滚。 */
public interface PermissionAdmin {
    record Result(PermissionReceipt receipt, boolean before, String auditId) {}
    Result change(String actorId, String accountId, String permission, boolean grant,
                             String reason, String trace);
}
