package com.sky.wms.config;

import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.Permissions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** 权限隔离与 OIDC 角色映射单测。 */
class AuthLogicTest {

    @Test
    void permissionMatrixIsolatesRoles() {
        assertTrue(Permissions.has(CurrentUser.ROLE_ADMIN, Permissions.ADMIN));
        assertTrue(Permissions.has(CurrentUser.ROLE_OPERATOR, Permissions.OPERATE));
        assertFalse(Permissions.has(CurrentUser.ROLE_OPERATOR, Permissions.ADMIN));
        assertTrue(Permissions.has(CurrentUser.ROLE_VIEWER, Permissions.READ));
        assertFalse(Permissions.has(CurrentUser.ROLE_VIEWER, Permissions.OPERATE));
        assertFalse(Permissions.has("unknown", Permissions.READ));
    }

    @Test
    void oidcRoleMappingTakesLowerPrivilege() {
        assertEquals(CurrentUser.ROLE_ADMIN, OidcRoleMapping.highestLocalRole(
                new HashSet<>(Arrays.asList("operator", "warehouse-admin"))));
        assertNull(OidcRoleMapping.highestLocalRole(
                new HashSet<>(Arrays.asList("offline_access"))));
        // 本地 operator + 令牌 admin -> 有效 operator（不扩大权限）
        assertEquals(CurrentUser.ROLE_OPERATOR, OidcRoleMapping.effectiveRole(
                CurrentUser.ROLE_OPERATOR, CurrentUser.ROLE_ADMIN));
        assertNull(OidcRoleMapping.effectiveRole(CurrentUser.ROLE_ADMIN, null));
    }
}
