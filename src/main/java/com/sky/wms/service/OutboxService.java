package com.sky.wms.service;

import com.alibaba.fastjson.JSON;
import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.integration.EventEnvelope;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Outbox 发事件：先落库 PENDING，Kafka 开时由 OutboxPublisher 定时发送，
 * 关时只落库可查。统一信封顶层 eventId/contractVersion/eventType/
 * aggregateId/aggregateVersion/occurredAt/payload；eventId 确定性派生
 * （禁止随机），aggregateVersion 按同聚合递增，分区键 = aggregateId。
 */
@Service
public class OutboxService {
    private final WmsMapper mapper;
    private final WmsProperties properties;

    public OutboxService(WmsMapper mapper, WmsProperties properties) {
        this.mapper = mapper;
        this.properties = properties;
    }

    /** 常规发布：聚合键由 payload 单号字段推导（旧调用兼容）。 */
    public Map<String, Object> publish(String eventType, Map<String, Object> payload) {
        return publish(eventType, aggregateOf(eventType, payload), payload);
    }

    /** 指定聚合键发布（分区键与版本递增口径）。 */
    public Map<String, Object> publish(String eventType, String aggregateId,
                                       Map<String, Object> payload) {
        String agg = aggregateId != null ? aggregateId : eventType;
        long version = 1L;
        for (Map<String, Object> row : mapper.listOutbox()) {
            if (agg.equals(R.str(row, "aggregateId"))) {
                version++;
            }
        }
        String occurredAt = LocalDateTime.now().toString();
        String eventId = EventEnvelope.deterministicEventId(eventType + "|" + agg
                + "|" + version + "|" + JSON.toJSONString(payload) + "|" + occurredAt);
        Map<String, Object> envelope = EventEnvelope.build(eventId,
                EventEnvelope.CONTRACT_VERSION, eventType, agg, version, occurredAt, payload);
        Map<String, Object> row = R.of("id", mapper.nextId(), "eventId", eventId,
                "topic", properties.getKafka().getWmsTopic(), "eventType", eventType,
                "aggregateId", agg, "aggregateVersion", version,
                "payload", JSON.toJSONString(envelope), "status", "PENDING",
                "retryCount", 0, "nextRetryAt", null, "lastError", null,
                "createdAt", ServiceSupport.now(), "sentAt", null);
        mapper.insertOutbox(row);
        return row;
    }

    /** 聚合键推导：作业单号优先，其次来源引用/批次。 */
    static String aggregateOf(String eventType, Map<String, Object> payload) {
        if (payload != null) {
            for (String key : new String[]{"waveCode", "inboundCode", "stocktakeCode",
                    "collectionCode", "sourceRef", "requisitionNumber", "batchNo",
                    "skuCode", "storeCode"}) {
                String v = R.str(payload, key);
                if (v != null && !v.trim().isEmpty()) {
                    return v;
                }
            }
        }
        return eventType;
    }

    /** 死信/失败重放：回 PENDING 清退避。 */
    public boolean replay(long id) {
        for (Map<String, Object> row : mapper.listOutbox()) {
            if (R.lng(row, "id") != null && R.lng(row, "id") == id) {
                row.put("status", "PENDING");
                row.put("nextRetryAt", null);
                row.put("lastError", null);
                mapper.updateOutbox(row);
                return true;
            }
        }
        return false;
    }

    /** 积压健康：发件箱/异常计数、最老积压时长、死信数与健康判定。 */
    public Map<String, Object> backlogHealth() {
        Map<String, Long> outboxByStatus = new LinkedHashMap<>();
        long pending = 0L;
        long dead = 0L;
        LocalDateTime oldest = null;
        for (Map<String, Object> row : mapper.listOutbox()) {
            String status = R.str(row, "status");
            outboxByStatus.merge(status, 1L, Long::sum);
            if ("PENDING".equals(status) || "FAILED".equals(status) || "DEAD".equals(status)) {
                pending++;
                LocalDateTime created = parseTime(R.str(row, "createdAt"));
                if (created != null && (oldest == null || created.isBefore(oldest))) {
                    oldest = created;
                }
            }
            if ("DEAD".equals(status)) {
                dead++;
            }
        }
        Map<String, Long> exceptionByStatus = new LinkedHashMap<>();
        for (Map<String, Object> row : mapper.listExceptionQueue()) {
            exceptionByStatus.merge(R.str(row, "status"), 1L, Long::sum);
        }
        Long oldestAge = oldest == null ? null
                : Math.max(0L, Duration.between(oldest, LocalDateTime.now()).getSeconds());
        Map<String, Object> health = new LinkedHashMap<>();
        health.put("outboxByStatus", outboxByStatus);
        health.put("exceptionByStatus", exceptionByStatus);
        health.put("pendingCount", pending);
        health.put("deadCount", dead);
        health.put("oldestPendingAgeSeconds", oldestAge);
        health.put("status", dead == 0 && (oldestAge == null || oldestAge <= 3600)
                ? "HEALTHY" : "DEGRADED");
        return health;
    }

    private static LocalDateTime parseTime(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public List<Map<String, Object>> list() {
        return mapper.listOutbox();
    }
}
