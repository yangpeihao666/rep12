package com.sky.wms.config;

import com.sky.wms.common.CurrentUser;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 集团 realm role -> WMS 本地角色映射（纯逻辑可单测）。
 * warehouse-admin/operator/viewer 与本地角色同名直映；group-admin 集团管理员映射仓库管理员。
 */
public final class OidcRoleMapping {
    private static final Map<String, String> MAPPING = new HashMap<>();
    static {
        MAPPING.put("group-admin", CurrentUser.ROLE_ADMIN);
        MAPPING.put("warehouse-admin", CurrentUser.ROLE_ADMIN);
        MAPPING.put("operator", CurrentUser.ROLE_OPERATOR);
        MAPPING.put("viewer", CurrentUser.ROLE_VIEWER);
        MAPPING.put("readonly", CurrentUser.ROLE_VIEWER);
        MAPPING.put("executive-readonly", CurrentUser.ROLE_VIEWER);
    }
    private OidcRoleMapping() {}
    /** 令牌角色集合 -> 最高本地角色；无可映射返回 null（拒绝登录）。 */
    public static String highestLocalRole(Set<String> tokenRoles) {
        String best = null;
        if (tokenRoles != null) {
            for (String r : tokenRoles) {
                String local = MAPPING.get(r);
                if (local != null && (best == null || CurrentUser.rank(local) > CurrentUser.rank(best))) {
                    best = local;
                }
            }
        }
        return best;
    }
    /** 有效角色 = 本地与令牌取低（不扩大权限）；任一为空返回 null。 */
    public static String effectiveRole(String localRole, String tokenRole) {
        if (localRole == null || tokenRole == null) return null;
        return CurrentUser.rank(localRole) <= CurrentUser.rank(tokenRole) ? localRole : tokenRole;
    }
}
