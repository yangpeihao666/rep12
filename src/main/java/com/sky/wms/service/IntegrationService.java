package com.sky.wms.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.wms.common.BizException;
import com.sky.wms.common.R;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 联动入站：消费 ERP 采购/MES 完工（inbound-events）与订货出库指令（outbound-events）
 * 生成入库/出库任务单。eventId 幂等（processed_event 去重），处理失败进异常队列可重试；
 * /api/integration/simulate 与 Kafka 消费者走同一 handle 处理链。
 */
@Service
public class IntegrationService {
    private final WmsMapper mapper;
    private final InboundService inboundService;
    private final WaveService waveService;
    public IntegrationService(WmsMapper mapper, InboundService inboundService,
                              WaveService waveService) {
        this.mapper = mapper; this.inboundService = inboundService; this.waveService = waveService;
    }

    /** 模拟入口：{topic,eventType,payload}，payload 可为对象或 JSON 字符串。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> simulate(Map<String, Object> input) {
        String topic = R.requireText(input, "topic", "topic");
        String eventType = R.requireText(input, "eventType", "eventType");
        Object payload = input.get("payload");
        String payloadJson = payload == null ? "{}"
                : payload instanceof String ? (String) payload : JSON.toJSONString(payload);
        return handle(topic, eventType, payloadJson);
    }

    /**
     * 统一处理链：幂等检查 -> 按事件类型生成单据 -> 记 processed；
     * 异常落异常队列并返回状态（不抛给 Kafka 消费者，避免毒丸阻塞分区）。
     */
    public Map<String, Object> handle(String topic, String eventType, String payloadJson) {
        JSONObject payload;
        try {
            payload = JSON.parseObject(payloadJson == null ? "{}" : payloadJson);
        } catch (RuntimeException e) {
            return enqueue(null, topic, eventType, payloadJson, "payload 不是合法 JSON");
        }
        String eventId = payload.getString("eventId");
        if (eventId == null || eventId.isEmpty()) {
            eventId = "SIM-" + UUID.randomUUID();
            payload.put("eventId", eventId);
        }
        for (Map<String, Object> p : mapper.listProcessedEvent()) {
            if (eventId.equals(R.str(p, "eventId"))) {
                return R.of("eventId", eventId, "status", "DUPLICATE",
                        "message", "eventId 已处理，幂等跳过");
            }
        }
        try {
            Map<String, Object> result = dispatch(eventType, payload);
            mapper.insertProcessedEvent(R.of("id", mapper.nextId(), "eventId", eventId,
                    "topic", topic, "eventType", eventType,
                    "processedAt", ServiceSupport.now()));
            return R.of("eventId", eventId, "status", "PROCESSED", "result", result);
        } catch (RuntimeException e) {
            return enqueue(eventId, topic, eventType, payload.toJSONString(), e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> dispatch(String eventType, JSONObject payload) {
        Map<String, Object> body = JSON.parseObject(payload.toJSONString(), Map.class);
        // 指令体可能包在 payload 字段里（与出站信封同构），也可能平铺
        if (body.get("payload") instanceof Map) {
            Map<String, Object> inner = new LinkedHashMap<>((Map<String, Object>) body.get("payload"));
            inner.putIfAbsent("eventId", body.get("eventId"));
            body = inner;
        }
        switch (eventType) {
            case "PURCHASE_ARRIVAL":
            case "ERP_PURCHASE":
                body.putIfAbsent("sourceType", "ERP_PURCHASE");
                return inboundService.createOrder(body);
            case "FINISHED_GOODS":
            case "MES_FINISHED":
                body.putIfAbsent("sourceType", "MES_FINISHED");
                return inboundService.createOrder(body);
            case "OUTBOUND_ORDER":
            case "REQUISITION":
            case "ORDER_OUTBOUND":
                return waveService.createOutbound(body);
            default:
                throw new BizException("不支持的事件类型：" + eventType);
        }
    }

    private Map<String, Object> enqueue(String eventId, String topic, String eventType,
                                        String payloadJson, String error) {
        Map<String, Object> row = R.of("id", mapper.nextId(), "eventId", eventId,
                "topic", topic, "eventType", eventType, "payload", payloadJson,
                "error", error, "status", "PENDING", "retryCount", 0,
                "createdAt", ServiceSupport.now());
        mapper.insertExceptionQueue(row);
        return R.of("eventId", eventId, "status", "EXCEPTION", "exceptionId", R.lng(row, "id"),
                "message", error);
    }

    public List<Map<String, Object>> outbox() { return mapper.listOutbox(); }
    public List<Map<String, Object>> exceptions() { return mapper.listExceptionQueue(); }

    /** 异常重试：重走处理链（eventId 幂等仍生效），成功置 RESOLVED。 */
    public Map<String, Object> retryException(long id) {
        Map<String, Object> row = ServiceSupport.byId(mapper.listExceptionQueue(), id, "异常记录");
        if ("RESOLVED".equals(R.str(row, "status"))) throw new BizException("异常已处理，无需重试");
        row.put("retryCount", R.int0(row, "retryCount") + 1);
        // 先移除旧异常再重处理，避免 handle 失败时新旧两条并存难分辨
        mapper.deleteExceptionQueue(id);
        Map<String, Object> result = handle(R.str(row, "topic"), R.str(row, "eventType"),
                R.str(row, "payload"));
        if ("PROCESSED".equals(R.str(result, "status"))
                || "DUPLICATE".equals(R.str(result, "status"))) {
            row.put("status", "RESOLVED");
            mapper.insertExceptionQueue(row);
            result.put("exceptionStatus", "RESOLVED");
        }
        return result;
    }
}
