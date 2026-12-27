package com.sky.wms.domain;

import com.sky.wms.common.BizException;

import java.util.*;

/**
 * 作业状态机（纯逻辑可单测）：入库单/波次/任务/出库单/盘点单合法迁移表。
 * 非法迁移抛 BizException，防重复确认、跳步审批把账做乱。
 */
public final class StateMachine {
    private static final Map<String, Map<String, Set<String>>> TABLE = new HashMap<>();
    static {
        // 入库：待收货 -> 已收货（质检） -> 上架中 -> 完成；越库直通单独终态
        // ASN 收货预告/预约：PREORDER -> 待收货/直接收货
        put("INBOUND", "PREORDER", "PENDING", "RECEIVED", "CANCELLED");
        put("INBOUND", "PENDING", "RECEIVED", "CANCELLED");
        put("INBOUND", "RECEIVED", "PUTAWAYING", "CROSS_DOCK", "COMPLETED");
        put("INBOUND", "PUTAWAYING", "COMPLETED");
        // 波次：已组波 -> 已下发 -> 拣货中 -> 已完成
        put("WAVE", "CREATED", "RELEASED", "CANCELLED");
        put("WAVE", "RELEASED", "PICKING", "COMPLETED");
        put("WAVE", "PICKING", "COMPLETED");
        // 任务：待作业 -> 作业中 -> 完成/缺货
        put("TASK", "PENDING", "IN_PROGRESS", "DONE", "SHORTAGE", "CANCELLED");
        put("TASK", "IN_PROGRESS", "DONE", "SHORTAGE");
        put("TASK", "SHORTAGE", "DONE");
        // 出库单：待组波 -> 已组波 -> 拣货 -> 已拣 -> 已打包 -> 已集货交接
        put("OUTBOUND", "PENDING", "WAVED", "CANCELLED");
        put("OUTBOUND", "WAVED", "PICKING", "PICKED", "SHORTAGE");
        put("OUTBOUND", "PICKING", "PICKED", "SHORTAGE");
        put("OUTBOUND", "SHORTAGE", "PICKED");
        put("OUTBOUND", "PICKED", "PACKED");
        put("OUTBOUND", "PACKED", "HANDED_OVER");
        // 盘点：已创建 -> 盘点中 -> 待审批 -> 已审批/已驳回
        put("STOCKTAKE", "CREATED", "COUNTING", "PENDING_APPROVAL");
        put("STOCKTAKE", "COUNTING", "PENDING_APPROVAL");
        put("STOCKTAKE", "PENDING_APPROVAL", "APPROVED", "REJECTED");
    }
    private StateMachine() {}
    private static void put(String kind, String from, String... tos) {
        TABLE.computeIfAbsent(kind, k -> new HashMap<>())
                .put(from, new HashSet<>(Arrays.asList(tos)));
    }
    public static boolean can(String kind, String from, String to) {
        Map<String, Set<String>> m = TABLE.get(kind);
        return m != null && m.getOrDefault(from, Collections.emptySet()).contains(to);
    }
    public static void require(String kind, String from, String to, String label) {
        if (from != null && from.equals(to)) return;
        if (!can(kind, from, to)) {
            throw new BizException(label + "状态不允许此操作：" + from + " -> " + to);
        }
    }
}
