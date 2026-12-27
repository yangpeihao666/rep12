package com.sky.wms.integration;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.wms.service.IntegrationService;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Kafka 入站消费者（开关默认关）：消费八系统现有事件——ERP inventory-events
 * （PURCHASE_RECEIVED）、MES production-events（WORK_ORDER_COMPLETED）、
 * 订货 requisition-events（REQUISITION_APPROVED）、ERP supplier-events
 * （ASN_CREATED）；无关事件由处理链登记 IGNORED 不进异常。
 * 与 /api/integration/simulate 同一处理链；手动 ack（ack-mode: manual），
 * 失败进异常队列自动重试，不阻塞分区。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "sky.wms.kafka", name = "enabled", havingValue = "true")
public class WmsEventConsumer {
    private final IntegrationService integrationService;

    public WmsEventConsumer(IntegrationService integrationService) {
        this.integrationService = integrationService;
    }

    @KafkaListener(topics = {"${sky.wms.kafka.inventory-topic:inventory-events}",
            "${sky.wms.kafka.production-topic:production-events}",
            "${sky.wms.kafka.requisition-topic:requisition-events}",
            "${sky.wms.kafka.supplier-topic:supplier-events}"},
            groupId = "sky-wms")
    public void onMessage(ConsumerRecord<String, String> record, Acknowledgment ack) {
        try {
            JSONObject body = null;
            try {
                body = JSON.parseObject(record.value());
            } catch (RuntimeException ignored) {
                // 解析失败交处理链进异常队列（原文保留）
            }
            String eventType = body == null ? null : body.getString("eventType");
            if (eventType == null && body != null && body.getJSONObject("payload") != null) {
                eventType = body.getJSONObject("payload").getString("eventType");
            }
            integrationService.handle(record.topic(), eventType, record.value());
        } catch (RuntimeException e) {
            log.warn("WMS 事件消费失败 topic={} err={}", record.topic(), e.getMessage());
        } finally {
            if (ack != null) ack.acknowledge();
        }
    }
}
