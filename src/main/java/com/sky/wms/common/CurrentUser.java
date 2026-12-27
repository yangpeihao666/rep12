package com.sky.wms.common;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 当前登录用户（JWT/OIDC 拦截器解析后放 ThreadLocal）。
 * 角色：warehouse-admin 全操作 / operator 作业确认 / viewer 只读（契约口径）。
 */
@Data
@AllArgsConstructor
public class CurrentUser {
    public static final String ROLE_ADMIN = "warehouse-admin";
    public static final String ROLE_OPERATOR = "operator";
    public static final String ROLE_VIEWER = "viewer";

    private Long userId;
    private String username;
    private String displayName;
    private String role;

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();
    public static void set(CurrentUser u) { HOLDER.set(u); }
    public static CurrentUser get() {
        CurrentUser u = HOLDER.get();
        if (u == null) throw new BizException("未登录或登录已过期");
        return u;
    }
    public static void clear() { HOLDER.remove(); }
    public boolean isAdmin() { return ROLE_ADMIN.equals(role); }
    /** 权限等级（OIDC 有效角色取低用）：admin 3 / operator 2 / viewer 1 / 未知 0。 */
    public static int rank(String role) {
        if (ROLE_ADMIN.equals(role)) return 3;
        if (ROLE_OPERATOR.equals(role)) return 2;
        if (ROLE_VIEWER.equals(role)) return 1;
        return 0;
    }
}
