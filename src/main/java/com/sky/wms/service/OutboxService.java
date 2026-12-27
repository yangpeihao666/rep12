package com.sky.wms.service;

import com.alibaba.fastjson.JSON;
import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * Outbox 发事件：先落库 PENDING（与作业同事务口径），Kafka 开时由 OutboxPublisher 定时发送，
 * 关时只落库可查（/api/integration/outbox）。eventId 全局唯一，下游按 eventId 幂等。
 */
@Service
public class OutboxService {
    private final WmsMapper mapper;
    private final WmsProperties properties;
    public OutboxService(WmsMapper mapper, WmsProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }

    public Map<String, Object> publish(String eventType, Map<String, Object> payload) {
        String eventId = "WMS-" + UUID.randomUUID();
        Map<String, Object> body = R.of("eventId", eventId, "eventType", eventType,
                "occurredAt", ServiceSupport.now(), "payload", payload);
        Map<String, Object> row = R.of("id", mapper.nextId(), "eventId", eventId,
                "topic", properties.getKafka().getWmsTopic(), "eventType", eventType,
                "payload", JSON.toJSONString(body), "status", "PENDING", "retryCount", 0,
                "createdAt", ServiceSupport.now(), "sentAt", null);
        mapper.insertOutbox(row);
        return row;
    }
}
