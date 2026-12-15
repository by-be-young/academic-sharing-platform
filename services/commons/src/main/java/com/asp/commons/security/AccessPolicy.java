package com.asp.commons.security;

import java.util.Set;

/** 路由权限先于业务执行，对象授权由业务控制器调用同一判定入口。 */
public final class AccessPolicy {
    private AccessPolicy() {}
    public static boolean protectedRoute(String method, String path) {
        if (path.equals("/api/v1/auth/me")) return true;
        if (path.startsWith("/api/v1/auth/") || path.equals("/api/v1/ping")) return false;
        if (!path.startsWith("/api/v1/")) return false;
        return path.startsWith("/api/v1/admin/") || !Set.of("GET", "HEAD").contains(method)
            || path.startsWith("/api/v1/claims") || path.startsWith("/api/v1/claim-")
            || path.matches("/api/v1/scholars/[^/]+/completeness");
    }
    public static void authorize(Identity identity, String path) {
        Permission required = path.startsWith("/api/v1/admin/collection") ? Permission.COLLECTION_MANAGE
            : path.startsWith("/api/v1/admin/claims") || path.startsWith("/api/v1/admin/claim-appeals")
                ? Permission.CLAIM_REVIEW
            : path.startsWith("/api/v1/admin/accounts") ? Permission.PERMISSION_CONFIGURE
            : path.startsWith("/api/v1/admin/governance") || path.startsWith("/api/v1/admin/audit")
                ? Permission.DATA_GOVERN : null;
        if (required != null) require(identity, required);
        if (path.startsWith("/api/v1/admin/") && required == null) {
            throw new AuthFailure(403, "Permission denied");
        }
    }
    public static void require(Identity identity, Permission permission) {
        if (identity == null) throw new AuthFailure(401, "Authentication required");
        if (!identity.permissions().contains(permission.code())) throw new AuthFailure(403, "Permission denied");
    }
    public static void object(Identity identity, Permission permission, String ownerId, boolean visible) {
        require(identity, permission);
        if (!identity.accountId().equals(ownerId) || !visible) throw new AuthFailure(403, "Object access denied");
    }
}
