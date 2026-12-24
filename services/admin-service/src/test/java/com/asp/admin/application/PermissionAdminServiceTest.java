package com.asp.admin.application;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PermissionAdminServiceTest {
    private PermissionReceipt receipt;
    private final PermissionAdminService service = new PermissionAdminService(
            (actorId, accountId, permission, grant, reason, trace) ->
                    new PermissionAdmin.Result(receipt = new PermissionReceipt(accountId, permission, grant), !grant, trace));

    @Test
    void deniesOwnAccount() {
        for (boolean grant : new boolean[]{true, false}) {
            var error = assertThrows(AdminProblem.class, () -> service.change(new Actor("1", Set.of(Permission.CONFIGURE)),
                    "1", new PermissionChange("data:govern", "调整"), grant, "t"));
            assertEquals(403, error.status());
            assertNull(receipt);
        }
    }

    @Test
    void requiresConfigurePermission() {
        var actor = new Actor("1", Set.of(Permission.COLLECTION));
        assertThrows(AdminProblem.class, () -> service.change(actor, "2",
                new PermissionChange("data:govern", "调整职责"), true, "t"));
    }

    @Test
    void grantsAndRevokesKnownPermission() {
        var actor = new Actor("1", Set.of(Permission.CONFIGURE));
        assertEquals(true, service.change(actor, "2",
                new PermissionChange("data:govern", " 调整职责 "), true, "t").granted());
        assertEquals("data:govern", receipt.permission());
        assertEquals(false, service.change(actor, "2",
                new PermissionChange("claim:review", "离岗"), false, "t").granted());
    }

    @Test
    void rejectsBadAccountAndInput() {
        var actor = new Actor("1", Set.of(Permission.CONFIGURE));
        assertThrows(AdminProblem.class, () -> service.change(actor, "x",
                new PermissionChange("data:govern", "原因"), true, "t"));
        assertThrows(AdminProblem.class, () -> service.change(actor, "2",
                new PermissionChange("root", "原因"), true, "t"));
        assertThrows(AdminProblem.class, () -> service.change(actor, "2",
                new PermissionChange("data:govern", " "), true, "t"));
    }
}