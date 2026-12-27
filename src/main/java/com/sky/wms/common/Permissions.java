package com.sky.wms.common;

import java.util.*;

/**
 * 角色 -> 权限码矩阵（代码内维护，可审计可单测，同 TMS 口径）。
 * warehouse-admin 全操作；operator 作业确认（收货/上架/拣货/盘点录入/移库补货冻结）；
 * viewer 只读。波次生成下发、盘点创建审批、集成模拟重试是管理员职责，operator 不可。
 */
public final class Permissions {
    public static final String READ = "wms:read";
    public static final String OPERATE = "wms:operate";
    public static final String ADMIN = "wms:admin";

    private static final Map<String, Set<String>> ROLE_PERMISSIONS = new HashMap<>();
    static {
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_ADMIN, new HashSet<>(Arrays.asList(READ, OPERATE, ADMIN)));
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_OPERATOR, new HashSet<>(Arrays.asList(READ, OPERATE)));
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_VIEWER, new HashSet<>(Collections.singletonList(READ)));
    }
    private Permissions() {}
    public static boolean has(String role, String permission) {
        Set<String> s = role == null ? null : ROLE_PERMISSIONS.get(role);
        return s != null && s.contains(permission);
    }
}
