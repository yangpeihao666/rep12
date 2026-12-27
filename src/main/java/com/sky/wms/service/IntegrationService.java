package com.sky.wms.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.sky.wms.common.BizException;
import com.sky.wms.common.R;
import com.sky.wms.integration.EventEnvelope;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * 联动入站（八系统现有事件，不再用自创 inbound/outbound-events）：
 * - ERP inventory-events PURCHASE_RECEIVED -> 入库任务（收货上架）；
 * - MES production-events WORK_ORDER_COMPLETED -> 入库任务（半成品上架）；
 * - 订货 requisition-events REQUISITION_APPROVED -> 出库单 + 组波指令；
 * - ERP supplier-events ASN_CREATED -> 收货预告/预约单（PREORDER）。
 * 同 topic 无关事件（LOW_STOCK/REQUISITION_SHIPPED/MATERIAL_CONSUMED/
 * RFQ_* 等）只登记 IGNORED，不进异常队列。解析失败进异常；缺 eventId
 * 能确定性派生则派生、派生不出拒绝进异常（禁止随机）。
 * 幂等先登记唯一键（processed_event.event_id 唯一约束）再处理，
 * 处理失败登记置 FAILED 允许重试重放，成功置 PROCESSED。
 * /api/integration/simulate 与 Kafka 消费者走同一 handle 处理链，
 * simulate 的 payload 可传生产端信封原文（契约测试口径）。
 */
@Service
public class IntegrationService {
    private final WmsMapper mapper;
    private final InboundService inboundService;
    private final WaveService waveService;

    public IntegrationService(WmsMapper mapper, InboundService inboundService,
                              WaveService waveService) {
        this.mapper = mapper;
        this.inboundService = inboundService;
        this.waveService = waveService;
    }

    /** 模拟入口：{topic,eventType,payload}，payload 可为信封对象/原文字符串。 */
    public Map<String, Object> simulate(Map<String, Object> input) {
        String topic = R.requireText(input, "topic", "topic");
        String eventType = R.str(input, "eventType");
        Object payload = input.get("payload");
        String payloadJson = payload == null ? "{}"
                : payload instanceof String ? (String) payload : JSON.toJSONString(payload);
        return handle(topic, eventType, payloadJson);
    }

    /**
     * 统一处理链：解析信封（顶层优先、旧位兼容）-> 幂等先登记 ->
     * 无关事件 IGNORED / 相关事件生成单据 -> 登记置 PROCESSED；
     * 失败落异常队列并返回状态（不抛给 Kafka 消费者，避免毒丸阻塞分区）。
     */
    public Map<String, Object> handle(String topic, String eventType, String payloadJson) {
        JSONObject root;
        try {
            root = JSON.parseObject(payloadJson == null ? "{}" : payloadJson);
            if (root == null) {
                throw new IllegalArgumentException("payload 不是 JSON 对象");
            }
        } catch (RuntimeException e) {
            return enqueue(EventEnvelope.parseErrorId(payloadJson), topic, eventType,
                    payloadJson, "事件解析失败：" + e.getMessage());
        }
        JSONObject biz = root.getJSONObject("payload") != null
                ? root.getJSONObject("payload") : root;
        String type = firstText(root.getString("eventType"), biz.getString("eventType"),
                eventType);
        String aggregateId = firstText(root.getString("aggregateId"),
                biz.getString("aggregateId"), aggregateOf(biz));
        String occurredAt = firstText(root.getString("occurredAt"),
                biz.getString("occurredAt"));
        String eventId = firstText(root.getString("eventId"), biz.getString("eventId"));
        if (eventId == null) {
            eventId = EventEnvelope.deriveMissingEventId(type, aggregateId, occurredAt);
            if (eventId == null) {
                return enqueue(EventEnvelope.parseErrorId(payloadJson), topic, type,
                        payloadJson, "事件缺少 eventId 且无聚合键可派生，拒绝处理");
            }
        }
        // 幂等先登记唯一键再处理
        Map<String, Object> exist = processedByEventId(eventId);
        if (exist != null && !"FAILED".equals(R.str(exist, "status"))) {
            return R.of("eventId", eventId, "status", "DUPLICATE",
                    "message", "eventId 已登记，幂等跳过");
        }
        Map<String, Object> registration = exist;
        if (registration == null) {
            registration = R.of("id", mapper.nextId(), "eventId", eventId,
                    "topic", topic, "eventType", type, "aggregateId", aggregateId,
                    "status", "PROCESSING", "payload", payloadJson,
                    "processedAt", ServiceSupport.now());
            try {
                mapper.insertProcessedEvent(registration);
            } catch (RuntimeException e) {
                // 唯一约束冲突 = 并发重复登记
                return R.of("eventId", eventId, "status", "DUPLICATE",
                        "message", "eventId 并发重复登记，幂等跳过");
            }
        }
        if (!isRelevant(topic, type)) {
            updateRegistration(registration, "IGNORED");
            return R.of("eventId", eventId, "status", "IGNORED",
                    "message", "无关事件只登记不处理：" + topic + "/" + type);
        }
        try {
            Map<String, Object> result = dispatch(topic, type, biz);
            updateRegistration(registration, "PROCESSED");
            resolveExceptions(eventId);
            return R.of("eventId", eventId, "status", "PROCESSED", "result", result);
        } catch (RuntimeException e) {
            updateRegistration(registration, "FAILED");
            return enqueue(eventId, topic, type, payloadJson, e.getMessage());
        }
    }

    /** 相关事件判定：topic 与类型双认，旧 simulate 形态兼容保留。 */
    static boolean isRelevant(String topic, String type) {
        if (type == null) {
            return false;
        }
        switch (type) {
            case "PURCHASE_RECEIVED":
            case "WORK_ORDER_COMPLETED":
            case "REQUISITION_APPROVED":
            case "ASN_CREATED":
                return true;
            // 旧自创指令兼容（存量模拟入口），新联动一律走上面四类
            case "PURCHASE_ARRIVAL":
            case "ERP_PURCHASE":
            case "FINISHED_GOODS":
            case "MES_FINISHED":
            case "OUTBOUND_ORDER":
                return true;
            default:
                return false;
        }
    }

    private Map<String, Object> dispatch(String topic, String type, JSONObject biz) {
        switch (type) {
            case "PURCHASE_RECEIVED":
                return inboundService.createOrder(purchaseReceivedInput(biz));
            case "WORK_ORDER_COMPLETED":
                return inboundService.createOrder(workOrderInput(biz));
            case "ASN_CREATED":
                return inboundService.createOrder(asnInput(biz));
            case "REQUISITION_APPROVED": {
                Map<String, Object> order = waveService.createOutbound(requisitionInput(biz));
                // 生成出库波次指令：待组波出库单立即组波（线路+时段分组）
                List<Map<String, Object>> waves = waveService.generate();
                Map<String, Object> result = new LinkedHashMap<>(order);
                result.put("waves", waves);
                return result;
            }
            case "PURCHASE_ARRIVAL":
            case "ERP_PURCHASE": {
                Map<String, Object> body = toMap(biz);
                body.putIfAbsent("sourceType", "ERP_PURCHASE");
                return inboundService.createOrder(body);
            }
            case "FINISHED_GOODS":
            case "MES_FINISHED": {
                Map<String, Object> body = toMap(biz);
                body.putIfAbsent("sourceType", "MES_FINISHED");
                return inboundService.createOrder(body);
            }
            case "OUTBOUND_ORDER":
                return waveService.createOutbound(toMap(biz));
            default:
                throw new BizException("不支持的事件类型：" + type);
        }
    }

    /** ERP 采购收货 -> 入库任务：lines/items 逐行物料批次数量温区。 */
    private Map<String, Object> purchaseReceivedInput(JSONObject biz) {
        List<Map<String, Object>> lines = normalizeLines(biz);
        if (lines.isEmpty()) {
            throw new BizException("PURCHASE_RECEIVED 缺少 lines/items 明细");
        }
        return R.of("sourceType", "ERP_PURCHASE",
                "sourceRef", firstText(biz.getString("receiptNo"), biz.getString("poNo")),
                "supplier", biz.getString("supplierName"),
                "supplierCode", biz.getString("supplierCode"),
                "poNumber", biz.getString("poNo"),
                "warehouseCode", biz.getString("warehouseCode"),
                "lines", lines);
    }

    /** MES 完工 -> 入库任务：productCode/batchNo/quantity 单行。 */
    private Map<String, Object> workOrderInput(JSONObject biz) {
        String sku = firstText(biz.getString("productCode"), biz.getString("itemCode"),
                biz.getString("skuCode"));
        if (sku == null) {
            throw new BizException("WORK_ORDER_COMPLETED 缺少 productCode");
        }
        BigDecimal qty = decimal(biz.get("quantity"));
        if (qty == null) {
            qty = decimal(biz.get("goodQty"));
        }
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("WORK_ORDER_COMPLETED quantity 必须大于0");
        }
        Map<String, Object> line = R.of("skuCode", sku,
                "skuName", biz.getString("productName"),
                "qty", qty.intValue(),
                "batchNo", biz.getString("batchNo"),
                "expiryDate", biz.getString("expiryDate"),
                "tempZone", firstText(biz.getString("tempZone"), "AMBIENT"));
        return R.of("sourceType", "MES_FINISHED",
                "sourceRef", firstText(biz.getString("workOrderNo"),
                        biz.getString("workOrderId")),
                "supplier", "中央厨房",
                "warehouseCode", biz.getString("warehouseCode"),
                "lines", Collections.singletonList(line));
    }

    /** ASN -> 收货预告/预约：PREORDER 单，带供应商/采购单/预计到货。 */
    private Map<String, Object> asnInput(JSONObject biz) {
        List<Map<String, Object>> lines = normalizeLines(biz);
        if (lines.isEmpty()) {
            throw new BizException("ASN_CREATED 缺少 lines 明细");
        }
        return R.of("sourceType", "SUPPLIER_ASN",
                "status", "PREORDER",
                "sourceRef", biz.getString("asnNo"),
                "supplier", biz.getString("supplierName"),
                "supplierCode", biz.getString("supplierCode"),
                "poNumber", firstText(biz.getString("poNumber"), biz.getString("poNo")),
                "expectedArrivalDate", biz.getString("expectedArrivalDate"),
                "warehouseCode", biz.getString("warehouseCode"),
                "lines", lines);
    }

    /** 订货审批 -> 出库单：门店/配送日/班次/明细（itemCode 映射 SKU）。 */
    private Map<String, Object> requisitionInput(JSONObject biz) {
        String storeCode = firstText(biz.getString("storeCode"));
        if (storeCode == null) {
            throw new BizException("REQUISITION_APPROVED 缺少 storeCode");
        }
        List<Map<String, Object>> lines = normalizeLines(biz);
        if (lines.isEmpty()) {
            throw new BizException("REQUISITION_APPROVED 缺少 items 明细");
        }
        String deliveryDate = firstText(biz.getString("expectedDeliveryDate"),
                biz.getString("deliveryDate"));
        return R.of("storeCode", storeCode,
                "storeName", biz.getString("storeName"),
                "routeCode", firstText(biz.getString("routeCode"), storeCode),
                "timeSlot", firstText(biz.getString("deliveryShift"),
                        biz.getString("timeSlot"), "06:00"),
                "sourceRef", biz.getString("requisitionNumber"),
                "requisitionNumber", biz.getString("requisitionNumber"),
                "deliveryDate", deliveryDate != null ? deliveryDate
                        : LocalDate.now().toString(),
                "lines", lines);
    }

    /** 明细归一：lines/items 任一，字段别名收敛为入库/出库单口径。 */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> normalizeLines(JSONObject biz) {
        JSONArray array = biz.getJSONArray("lines");
        if (array == null) {
            array = biz.getJSONArray("items");
        }
        List<Map<String, Object>> lines = new ArrayList<>();
        if (array == null) {
            return lines;
        }
        for (int i = 0; i < array.size(); i++) {
            JSONObject o = array.getJSONObject(i);
            if (o == null) {
                throw new BizException("明细行不是 JSON 对象：lines[" + i + "]");
            }
            String sku = firstText(o.getString("skuCode"), o.getString("itemCode"),
                    o.getString("materialCode"), o.getString("productCode"));
            if (sku == null) {
                throw new BizException("明细缺少 skuCode/itemCode：lines[" + i + "]");
            }
            BigDecimal qty = decimal(o.get("qty"));
            if (qty == null) {
                qty = decimal(o.get("quantity"));
            }
            if (qty == null) {
                qty = decimal(o.get("qtyBase"));
            }
            if (qty == null) {
                qty = decimal(o.get("acceptedQty"));
            }
            if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException("明细数量必须大于0：lines[" + i + "]");
            }
            lines.add(R.of("skuCode", sku,
                    "skuName", firstText(o.getString("skuName"), o.getString("materialName"),
                            o.getString("itemName"), o.getString("name")),
                    "qty", qty.intValue(),
                    "batchNo", o.getString("batchNo"),
                    "expiryDate", o.getString("expiryDate"),
                    "tempZone", firstText(o.getString("tempZone"), "AMBIENT")));
        }
        return lines;
    }

    private Map<String, Object> processedByEventId(String eventId) {
        for (Map<String, Object> p : mapper.listProcessedEvent()) {
            if (eventId.equals(R.str(p, "eventId"))) {
                return p;
            }
        }
        return null;
    }

    private void updateRegistration(Map<String, Object> registration, String status) {
        registration.put("status", status);
        registration.put("processedAt", ServiceSupport.now());
        mapper.updateProcessedEvent(registration);
    }

    private void resolveExceptions(String eventId) {
        for (Map<String, Object> row : mapper.listExceptionQueue()) {
            if (eventId.equals(R.str(row, "eventId"))
                    && !"RESOLVED".equals(R.str(row, "status"))) {
                row.put("status", "RESOLVED");
                row.put("updatedAt", ServiceSupport.now());
                mapper.updateExceptionQueue(row);
            }
        }
    }

    private Map<String, Object> enqueue(String eventId, String topic, String eventType,
                                        String payloadJson, String error) {
        Map<String, Object> row = R.of("id", mapper.nextId(), "eventId", eventId,
                "topic", topic, "eventType", eventType, "payload", payloadJson,
                "error", error, "status", "OPEN", "retryCount", 0,
                "createdAt", ServiceSupport.now(), "updatedAt", ServiceSupport.now(),
                "nextRetryAt", null);
        mapper.insertExceptionQueue(row);
        return R.of("eventId", eventId, "status", "EXCEPTION",
                "exceptionId", R.lng(row, "id"), "message", error);
    }

    public List<Map<String, Object>> outbox() {
        return mapper.listOutbox();
    }

    public List<Map<String, Object>> exceptions() {
        return mapper.listExceptionQueue();
    }

    /** 异常重试：重走处理链（登记 FAILED 允许重放），成功置 RESOLVED。 */
    public Map<String, Object> retryException(long id) {
        Map<String, Object> row = ServiceSupport.byId(mapper.listExceptionQueue(), id, "异常记录");
        if ("RESOLVED".equals(R.str(row, "status"))) {
            throw new BizException("异常已处理，无需重试");
        }
        row.put("retryCount", R.int0(row, "retryCount") + 1);
        row.put("updatedAt", ServiceSupport.now());
        mapper.updateExceptionQueue(row);
        Map<String, Object> result = handle(R.str(row, "topic"), R.str(row, "eventType"),
                R.str(row, "payload"));
        if ("PROCESSED".equals(R.str(result, "status"))
                || "DUPLICATE".equals(R.str(result, "status"))
                || "IGNORED".equals(R.str(result, "status"))) {
            // handle 成功已 resolve 同 eventId 异常；此处兜底当前行
            Map<String, Object> current = ServiceSupport.byId(
                    mapper.listExceptionQueue(), id, "异常记录");
            current.put("status", "RESOLVED");
            current.put("updatedAt", ServiceSupport.now());
            mapper.updateExceptionQueue(current);
            result.put("exceptionStatus", "RESOLVED");
        }
        return result;
    }

    /**
     * 异常自动重试（定时与手动共用）：OPEN 且未超上限、退避到期的逐条重放，
     * 批量上限防打爆；失败写退避下次时间（封顶）。
     */
    public Map<String, Object> autoRetryExceptions(int batchSize, int maxAutoRetry,
                                                   long backoffBaseSeconds,
                                                   long backoffCapSeconds) {
        int limit = Math.max(1, batchSize);
        int attempted = 0;
        int succeeded = 0;
        for (Map<String, Object> row : mapper.listExceptionQueue()) {
            if (attempted >= limit) {
                break;
            }
            if (!"OPEN".equals(R.str(row, "status"))
                    && !"PENDING".equals(R.str(row, "status"))) {
                continue;
            }
            if (R.int0(row, "retryCount") >= Math.max(1, maxAutoRetry)) {
                continue;
            }
            String next = R.str(row, "nextRetryAt");
            if (next != null && !next.trim().isEmpty()) {
                try {
                    if (java.time.LocalDateTime.parse(next.replace(' ', 'T'))
                            .isAfter(java.time.LocalDateTime.now())) {
                        continue;
                    }
                } catch (RuntimeException ignored) {
                    // 时间格式异常按到期处理
                }
            }
            attempted++;
            Map<String, Object> result = retryException(R.lng(row, "id"));
            if ("PROCESSED".equals(R.str(result, "status"))
                    || "DUPLICATE".equals(R.str(result, "status"))
                    || "IGNORED".equals(R.str(result, "status"))) {
                succeeded++;
            } else {
                Map<String, Object> current = ServiceSupport.byId(
                        mapper.listExceptionQueue(), R.lng(row, "id"), "异常记录");
                current.put("nextRetryAt", EventEnvelope.nextRetryAt(
                        R.int0(current, "retryCount"), backoffBaseSeconds,
                        backoffCapSeconds).toString());
                mapper.updateExceptionQueue(current);
            }
        }
        return R.of("attempted", attempted, "succeeded", succeeded,
                "batchSize", limit, "maxAutoRetry", maxAutoRetry);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(JSONObject biz) {
        return JSON.parseObject(biz.toJSONString(), Map.class);
    }

    private static String aggregateOf(JSONObject biz) {
        for (String key : new String[]{"receiptNo", "poNo", "poNumber", "workOrderNo",
                "requisitionNumber", "asnNo", "paymentNo", "period", "sourceRef"}) {
            String v = biz.getString(key);
            if (v != null && !v.trim().isEmpty()) {
                return v;
            }
        }
        return null;
    }

    private static String firstText(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return null;
    }

    private static BigDecimal decimal(Object v) {
        if (v == null || String.valueOf(v).trim().isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BizException("数量数值非法：" + v);
        }
    }
}
