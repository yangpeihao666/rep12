package com.sky.wms.integration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 八系统统一事件信封（WMS 侧实现，与 ERP/TMS/财务同口径）：
 * 顶层固定 eventId、contractVersion、eventType、aggregateId、
 * aggregateVersion、occurredAt、payload；消费端兼容旧位置
 * （contractVersion/eventId 等曾放在 payload 内，解析时顶层优先、旧位兜底）。
 *
 * eventId 禁止随机兜底：生产端由「事件类型+聚合+版本+业务内容+发生时间」
 * 确定性派生（同输入同 id，重放不产生新 id）；消费端缺 eventId 时，
 * 能由 aggregateId+eventType+occurredAt 确定性派生则派生，
 * 派生不出（无聚合键）直接拒绝进异常队列，绝不随机生成掩盖上游缺陷。
 */
public final class EventEnvelope {

    /** 当前契约版本（inventory/supplier/finance/wms 事件均为 v1）。 */
    public static final int CONTRACT_VERSION = 1;

    private EventEnvelope() {
    }

    /** 组装统一信封（字段顺序固定，便于原文比对与契约测试）。 */
    public static Map<String, Object> build(String eventId, int contractVersion,
                                            String eventType, String aggregateId,
                                            long aggregateVersion, String occurredAt,
                                            Object payload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("contractVersion", contractVersion);
        envelope.put("eventType", eventType);
        envelope.put("aggregateId", aggregateId);
        envelope.put("aggregateVersion", aggregateVersion);
        envelope.put("occurredAt", occurredAt);
        envelope.put("payload", payload);
        return envelope;
    }

    /** 生产端确定性 eventId：种子相同则 id 相同（内容寻址式幂等）。 */
    public static String deterministicEventId(String seed) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(String.valueOf(seed).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            // 拼成 UUID 外形，兼容下游按 UUID 形态校验的老消费者
            return hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-"
                    + hex.substring(12, 16) + "-" + hex.substring(16, 20) + "-"
                    + hex.substring(20, 32);
        } catch (Exception e) {
            throw new IllegalStateException("eventId 派生失败", e);
        }
    }

    /**
     * 消费端缺 eventId 时的确定性派生：必须有 eventType 与 aggregateId
     * （或业务键），否则返回 null 表示拒绝（调用方进异常队列）。
     * occurredAt 参与派生：同聚合不同时刻的同类事件不误判重复；
     * 旧事件无 occurredAt 时退化为类型+聚合（同聚合只认一次，宁严勿松）。
     */
    public static String deriveMissingEventId(String eventType, String aggregateId,
                                              String occurredAt) {
        if (eventType == null || eventType.trim().isEmpty()
                || aggregateId == null || aggregateId.trim().isEmpty()) {
            return null;
        }
        return "derived-" + deterministicEventId(eventType.trim() + "|"
                + aggregateId.trim() + "|" + (occurredAt == null ? "" : occurredAt.trim()));
    }

    /** 解析失败登记用的确定性伪 id：同原文同 id，重复毒丸不堆积新行。 */
    public static String parseErrorId(String rawJson) {
        return "PARSE-" + deterministicEventId(rawJson == null ? "" : rawJson).substring(0, 13);
    }

    /**
     * 发布/重试退避（秒）：指数退避封顶。retryCount 为已失败次数（从 0 起），
     * 第 1 次失败等 base 秒，之后翻倍，最高 cap 秒，防止故障期打爆下游。
     */
    public static long backoffSeconds(int retryCount, long baseSeconds, long capSeconds) {
        long base = Math.max(1L, baseSeconds);
        long cap = Math.max(base, capSeconds);
        int shift = Math.min(Math.max(retryCount, 0), 20);
        long value = base << shift;
        if (value < 0 || value > cap) {
            return cap;
        }
        return Math.max(base, value);
    }

    /** 下次可重试时间 = 现在 + 退避秒数。 */
    public static LocalDateTime nextRetryAt(int retryCount, long baseSeconds, long capSeconds) {
        return LocalDateTime.now().plusSeconds(backoffSeconds(retryCount, baseSeconds, capSeconds));
    }
}
