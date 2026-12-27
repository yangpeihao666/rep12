package com.sky.wms.integration;

import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.mapper.WmsMapper;
import com.sky.wms.service.ServiceSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Outbox 发布器：定时扫 PENDING 事件，Kafka 开时发送 wms-events 并置 SENT；
 * 关时只落库（本地演示可查 /api/integration/outbox），不连 broker。
 */
@Slf4j
@Component
public class OutboxPublisher {
    private final WmsMapper mapper;
    private final WmsProperties properties;
    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate;
    public OutboxPublisher(WmsMapper mapper, WmsProperties properties,
                           ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate) {
        this.mapper = mapper; this.properties = properties; this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelay = 5000)
    public void publishPending() {
        if (!properties.getKafka().isEnabled()) return;
        KafkaTemplate<String, String> template = kafkaTemplate.getIfAvailable();
        if (template == null) return;
        for (Map<String, Object> row : mapper.listOutbox()) {
            if (!"PENDING".equals(R.str(row, "status"))) continue;
            try {
                template.send(R.str(row, "topic"), R.str(row, "eventType"),
                        R.str(row, "payload")).get();
                row.put("status", "SENT");
                row.put("sentAt", ServiceSupport.now());
            } catch (Exception e) {
                row.put("retryCount", R.int0(row, "retryCount") + 1);
                if (R.int0(row, "retryCount") >= 5) row.put("status", "FAILED");
                log.warn("Outbox 发送失败 eventId={} err={}", R.str(row, "eventId"), e.getMessage());
            }
            mapper.updateOutbox(row);
        }
    }
}
