package com.sky.wms.integration;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.mapper.WmsMapper;
import com.sky.wms.service.ServiceSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Outbox 发布器：定时扫到期 PENDING/FAILED（批量上限可配），Kafka 开时发送
 * wms-events 并置 SENT；失败指数退避封顶（nextRetryAt），超上限进死信 DEAD，
 * 死信经 /api/integration/outbox/{id}/replay 重放。分区键 = aggregateId
 * （旧口径用 eventType 会把同聚合事件打散到不同分区，禁止再用）。
 */
@Slf4j
@Component
public class OutboxPublisher {
    private final WmsMapper mapper;
    private final WmsProperties properties;
    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate;

    public OutboxPublisher(WmsMapper mapper, WmsProperties properties,
                           ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate) {
        this.mapper = mapper;
        this.properties = properties;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelay = 5000)
    public void publishPending() {
        if (!properties.getKafka().isEnabled()) return;
        KafkaTemplate<String, String> template = kafkaTemplate.getIfAvailable();
        if (template == null) return;
        int batch = Math.max(1, properties.getKafka().getOutboxBatchSize());
        int sent = 0;
        for (Map<String, Object> row : mapper.listOutbox()) {
            if (sent >= batch) break;
            String status = R.str(row, "status");
            if (!"PENDING".equals(status) && !"FAILED".equals(status)) continue;
            if (!due(R.str(row, "nextRetryAt"))) continue;
            sent++;
            try {
                template.send(R.str(row, "topic"), partitionKey(row),
                        R.str(row, "payload")).get();
                row.put("status", "SENT");
                row.put("sentAt", ServiceSupport.now());
                row.put("nextRetryAt", null);
                row.put("lastError", null);
            } catch (Exception e) {
                int retry = R.int0(row, "retryCount") + 1;
                row.put("retryCount", retry);
                boolean dead = retry >= Math.max(1, properties.getKafka().getOutboxMaxRetry());
                row.put("status", dead ? "DEAD" : "FAILED");
                row.put("nextRetryAt", dead ? null : EventEnvelope.nextRetryAt(retry,
                        properties.getKafka().getOutboxBackoffBaseSeconds(),
                        properties.getKafka().getOutboxBackoffCapSeconds()).toString());
                row.put("lastError", e.getMessage());
                log.warn("Outbox 发送失败 eventId={} retry={} dead={} err={}",
                        R.str(row, "eventId"), retry, dead, e.getMessage());
            }
            mapper.updateOutbox(row);
        }
    }

    /** 分区键 = aggregateId（行字段优先，旧行从信封原文解析兜底）。 */
    static String partitionKey(Map<String, Object> row) {
        String aggregateId = R.str(row, "aggregateId");
        if (aggregateId != null && !aggregateId.trim().isEmpty()) {
            return aggregateId;
        }
        try {
            JSONObject envelope = JSON.parseObject(R.str(row, "payload"));
            if (envelope != null && envelope.getString("aggregateId") != null) {
                return envelope.getString("aggregateId");
            }
        } catch (RuntimeException ignored) {
            // 解析失败退回 eventId，仍保证单事件有序且不丢
        }
        return R.str(row, "eventId");
    }

    private static boolean due(String nextRetryAt) {
        if (nextRetryAt == null || nextRetryAt.trim().isEmpty()) return true;
        try {
            return !LocalDateTime.parse(nextRetryAt.replace(' ', 'T'))
                    .isAfter(LocalDateTime.now());
        } catch (RuntimeException e) {
            return true;
        }
    }
}
