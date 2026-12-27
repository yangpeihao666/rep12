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
 * Kafka 入站消费者（开关默认关）：ERP/MES 入库指令 + 订货出库指令。
 * 与 /api/integration/simulate 同一处理链（IntegrationService.handle，eventId 幂等、
 * 失败进异常队列）；处理完手动 ack，异常不阻塞分区（毒丸进队列人工重试）。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "sky.wms.kafka", name = "enabled", havingValue = "true")
public class WmsEventConsumer {
    private final IntegrationService integrationService;
    public WmsEventConsumer(IntegrationService integrationService) {
        this.integrationService = integrationService;
    }

    @KafkaListener(topics = {"${sky.wms.kafka.inbound-topic:inbound-events}",
            "${sky.wms.kafka.outbound-topic:outbound-events}"})
    public void onMessage(ConsumerRecord<String, String> record, Acknowledgment ack) {
        try {
            JSONObject body = JSON.parseObject(record.value());
            String eventType = body == null ? null : body.getString("eventType");
            if (eventType == null) eventType = record.key();
            integrationService.handle(record.topic(), eventType, record.value());
        } catch (RuntimeException e) {
            log.warn("WMS 事件消费失败 topic={} err={}", record.topic(), e.getMessage());
        } finally {
            if (ack != null) ack.acknowledge();
        }
    }
}
