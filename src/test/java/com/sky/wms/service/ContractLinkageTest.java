package com.sky.wms.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.mapper.InMemoryWmsMapper;
import com.sky.wms.mapper.WmsMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 八系统联动契约测试（WMS 侧）：入站消费现有事件（ERP/MES/订货/供应商），
 * 无关事件忽略；出站作业事件明细化与集货 storeCode。用生产端信封原文
 * （OutboxService 生成）喂入站处理链，禁止手搓信封冒充生产端。
 */
class ContractLinkageTest {

    private WmsMapper mapper;
    private InboundService inbound;
    private WaveService wave;
    private TaskService task;
    private IntegrationService integration;
    private InventoryService inventory;
    private OutboxService outbox;

    @BeforeEach
    void setUp() {
        mapper = new InMemoryWmsMapper(true);
        WmsProperties props = new WmsProperties();
        outbox = new OutboxService(mapper, props);
        inbound = new InboundService(mapper, outbox);
        wave = new WaveService(mapper, outbox, props);
        task = new TaskService(mapper, new StockOps(mapper), outbox, inbound);
        integration = new IntegrationService(mapper, inbound, wave);
        inventory = new InventoryService(mapper, new StockOps(mapper), outbox);
        CurrentUser.set(new CurrentUser(1L, "admin", "仓库管理员", CurrentUser.ROLE_ADMIN));
    }

    /** 以生产端 Outbox 信封原文投递入站（模拟上游系统原文）。 */
    private Map<String, Object> deliver(String topic, String eventType,
                                        String aggregateId, Map<String, Object> payload) {
        Map<String, Object> row = outbox.publish(eventType, aggregateId, payload);
        String raw = R.str(row, "payload");
        // 出站行不算入站登记，投递后移除以免污染断言
        mapper.deleteOutbox(R.lng(row, "id"));
        return integration.handle(topic, eventType, raw);
    }

    @Test
    void purchaseReceivedAndWorkOrderCreateInboundTasks() {
        int before = mapper.listInboundOrder().size();
        Map<String, Object> r1 = deliver("inventory-events", "PURCHASE_RECEIVED",
                "purchaseOrder:PO-100", R.of(
                        "receiptNo", "GR-100", "poNo", "PO-100",
                        "supplierCode", "SUP-001", "supplierName", "演示供应商",
                        "warehouseCode", "WH-CENTRAL",
                        "lines", List.of(R.of("itemCode", "ITEM-CHICKEN",
                                "skuName", "鸡胸肉", "quantity", "8000", "unit", "g",
                                "batchNo", "B-100", "expiryDate", "2027-01-10",
                                "tempZone", "CHILLED"))));
        assertEquals("PROCESSED", R.str(r1, "status"), String.valueOf(r1));
        Map<String, Object> r2 = deliver("production-events", "WORK_ORDER_COMPLETED",
                "WO-100", R.of("workOrderNo", "WO-100", "productCode", "SEM-SAUCE",
                        "productName", "半成品酱汁", "batchNo", "SEM-100",
                        "quantity", "500", "unit", "g", "warehouseCode", "WH-CENTRAL",
                        "expiryDate", "2027-01-05"));
        assertEquals("PROCESSED", R.str(r2, "status"), String.valueOf(r2));
        assertEquals(before + 2, mapper.listInboundOrder().size());
    }

    @Test
    void asnCreatesPreorderAndRequisitionCreatesWave() {
        Map<String, Object> asn = deliver("supplier-events", "ASN_CREATED", "asn:ASN-100",
                R.of("asnNo", "ASN-100", "supplierCode", "SUP-001",
                        "supplierName", "演示供应商", "poNumber", "PO-100",
                        "expectedArrivalDate", "2026-12-29", "warehouseCode", "WH-CENTRAL",
                        "lines", List.of(R.of("itemCode", "ITEM-CHICKEN",
                                "quantity", "8", "unit", "kg", "batchNo", "B-100",
                                "expiryDate", "2027-01-10", "tempZone", "CHILLED"))));
        assertEquals("PROCESSED", R.str(asn, "status"), String.valueOf(asn));
        boolean preorder = mapper.listInboundOrder().stream()
                .anyMatch(o -> "PREORDER".equals(R.str(o, "status"))
                        && "SUP-001".equals(R.str(o, "supplierCode"))
                        && "PO-100".equals(R.str(o, "poNumber")));
        assertTrue(preorder);

        Map<String, Object> req = deliver("requisition-events", "REQUISITION_APPROVED",
                "REQ-100", R.of("requisitionNumber", "REQ-100", "storeCode", "SH001",
                        "expectedDeliveryDate", "2026-12-28", "deliveryShift", "06:00",
                        "items", List.of(R.of("itemCode", "SKU-MILK",
                                "itemName", "鲜牛奶", "quantity", "10", "unit", "盒"))));
        assertEquals("PROCESSED", R.str(req, "status"), String.valueOf(req));
        boolean waved = mapper.listOutboundOrder().stream()
                .anyMatch(o -> "REQ-100".equals(R.str(o, "requisitionNumber"))
                        && R.lng(o, "waveId") != null);
        assertTrue(waved);
    }

    @Test
    void irrelevantEventsIgnoredNotException() {
        int exceptionsBefore = mapper.listExceptionQueue().size();
        Map<String, Object> r = deliver("inventory-events", "LOW_STOCK", "material:1",
                R.of("materialCode", "M-CHICKEN", "alertDate", "2026-12-27"));
        assertEquals("IGNORED", R.str(r, "status"));
        Map<String, Object> r2 = deliver("inventory-events", "REQUISITION_SHIPPED",
                "REQ-100", R.of("storeCode", "SH001"));
        assertEquals("IGNORED", R.str(r2, "status"));
        assertEquals(exceptionsBefore, mapper.listExceptionQueue().size());
    }

    @Test
    void missingEventIdDerivedOrRejectedNeverRandom() {
        // 有聚合键：确定性派生，重复投递幂等
        String raw = "{\"eventType\":\"PURCHASE_RECEIVED\",\"aggregateId\":\"PO-200\","
                + "\"occurredAt\":\"2026-12-27T10:00:00\",\"payload\":{"
                + "\"receiptNo\":\"GR-200\",\"poNo\":\"PO-200\",\"lines\":["
                + "{\"itemCode\":\"ITEM-CHICKEN\",\"quantity\":\"100\",\"batchNo\":\"B-200\"}]}}";
        assertEquals("PROCESSED", R.str(
                integration.handle("inventory-events", "PURCHASE_RECEIVED", raw), "status"));
        assertEquals("DUPLICATE", R.str(
                integration.handle("inventory-events", "PURCHASE_RECEIVED", raw), "status"));
        // 无聚合键：拒绝进异常
        String bad = "{\"eventType\":\"PURCHASE_RECEIVED\",\"payload\":{\"lines\":[]}}";
        assertEquals("EXCEPTION", R.str(
                integration.handle("inventory-events", "PURCHASE_RECEIVED", bad), "status"));
        // 解析失败进异常
        assertEquals("EXCEPTION", R.str(
                integration.handle("inventory-events", null, "not json"), "status"));
    }

    @Test
    void freezeUnfreezePublishDetailEvents() {
        inventory.freeze(R.of("skuCode", "SKU-MILK", "locationCode", "C01-01-1-1",
                "qty", 50, "reason", "质检隔离"));
        inventory.unfreeze(R.of("skuCode", "SKU-MILK", "locationCode", "C01-01-1-1",
                "qty", 50, "reason", "质检合格"));
        JSONObject unfrozen = null;
        for (Map<String, Object> row : mapper.listOutbox()) {
            if ("BATCH_UNFROZEN".equals(R.str(row, "eventType"))) {
                unfrozen = JSON.parseObject(R.str(row, "payload"));
            }
        }
        assertNotNull(unfrozen);
        // 统一信封顶层 + 行级明细
        assertEquals(1, unfrozen.getIntValue("contractVersion"));
        assertNotNull(unfrozen.getString("aggregateId"));
        JSONObject line = unfrozen.getJSONObject("payload")
                .getJSONArray("lines").getJSONObject(0);
        assertEquals("SKU-MILK", line.getString("itemCode"));
        assertEquals("50", line.getString("quantity"));
    }

    @Test
    void putawayAndCollectionCarryDetailAndStoreCode() {
        // 上架全链 -> PUTAWAY_COMPLETED 带行级明细
        Map<String, Object> order = mapper.listInboundOrder().get(0);
        inbound.receive(R.lng(order, "id"), null);
        Map<String, Object> view = inbound.putaway(R.lng(order, "id"), null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) view.get("tasks");
        for (Map<String, Object> t : tasks) {
            task.confirm(R.lng(t, "id"), R.of("scanCode", R.str(t, "toLocation"),
                    "qty", R.int0(t, "qty")));
        }
        JSONObject putaway = null;
        for (Map<String, Object> row : mapper.listOutbox()) {
            if ("PUTAWAY_COMPLETED".equals(R.str(row, "eventType"))) {
                putaway = JSON.parseObject(R.str(row, "payload"));
            }
        }
        assertNotNull(putaway);
        assertFalse(putaway.getJSONObject("payload").getJSONArray("lines").isEmpty());
        assertNotNull(putaway.getJSONObject("payload").getJSONArray("lines")
                .getJSONObject(0).getString("batchNo"));
    }
}
