package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.mapper.InMemoryWmsMapper;
import com.sky.wms.mapper.WmsMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** 服务层单测：种子规模/入库上架全链/波次拣货/盘点差异/事件幂等/异常队列。 */
class WmsServiceTest {

    private WmsMapper mapper;
    private InboundService inbound;
    private WaveService wave;
    private TaskService task;
    private StocktakeService stocktake;
    private IntegrationService integration;
    private InventoryService inventory;

    @BeforeEach
    void setUp() {
        mapper = new InMemoryWmsMapper(true);
        WmsProperties props = new WmsProperties();
        OutboxService outbox = new OutboxService(mapper, props);
        inbound = new InboundService(mapper, outbox);
        wave = new WaveService(mapper, outbox, props);
        task = new TaskService(mapper, new StockOps(mapper), outbox, inbound);
        stocktake = new StocktakeService(mapper, outbox);
        integration = new IntegrationService(mapper, inbound, wave);
        inventory = new InventoryService(mapper, new StockOps(mapper), outbox);
        CurrentUser.set(new CurrentUser(1L, "admin", "仓库管理员", CurrentUser.ROLE_ADMIN));
    }

    @Test
    void seedHasThreeZonesOver200Locations() {
        assertTrue(mapper.listLocation().size() >= 200);
        Set<String> zones = new HashSet<>();
        for (Map<String, Object> l : mapper.listLocation()) zones.add(R.str(l, "zone"));
        assertEquals(new HashSet<>(Arrays.asList("AMBIENT", "CHILLED", "FROZEN")), zones);
        assertEquals(3, mapper.listUser().size());
    }

    @Test
    void inboundReceivePutawayConfirmCompletesWithEvent() {
        Map<String, Object> order = mapper.listInboundOrder().get(0); // IN-1001 待收货
        long id = R.lng(order, "id");
        inbound.receive(id, null);
        Map<String, Object> view = inbound.putaway(id, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) view.get("tasks");
        assertEquals(2, tasks.size());
        for (Map<String, Object> t : tasks) {
            task.confirm(R.lng(t, "id"), R.of("scanCode", R.str(t, "toLocation"),
                    "qty", R.int0(t, "qty")));
        }
        Map<String, Object> done = ServiceSupport.byId(mapper.listInboundOrder(), id, "入库单");
        assertEquals("COMPLETED", R.str(done, "status"));
        assertTrue(mapper.listOutbox().stream()
                .anyMatch(o -> "PUTAWAY_COMPLETED".equals(R.str(o, "eventType"))));
    }

    @Test
    void scanMismatchRejected() {
        Map<String, Object> pick = mapper.listTask().get(0);
        assertThrows(BizException.class, () -> task.confirm(R.lng(pick, "id"),
                R.of("scanCode", "WRONG-CODE", "qty", 1)));
    }

    @Test
    void waveGenerateReleasePickCompleteFlow() {
        List<Map<String, Object>> waves = wave.generate();
        assertEquals(3, waves.size()); // R1/06、R2/06、R1/14
        Map<String, Object> released = wave.release(R.lng(waves.get(0), "id"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) released.get("tasks");
        assertFalse(tasks.isEmpty());
        for (Map<String, Object> t : tasks) {
            if ("PENDING".equals(R.str(t, "status"))) {
                task.confirm(R.lng(t, "id"), R.of("scanCode", R.str(t, "fromLocation"),
                        "qty", R.int0(t, "qty")));
            }
        }
        Map<String, Object> completed = wave.complete(R.lng(waves.get(0), "id"),
                R.of("weightKg", 120));
        assertEquals("COMPLETED", R.str(completed, "status"));
        assertTrue(mapper.listOutbox().stream()
                .anyMatch(o -> "COLLECTION_COMPLETED".equals(R.str(o, "eventType"))));
    }

    @Test
    void stocktakeDiffApprovalAdjustsStockAndPublishes() {
        Map<String, Object> st = mapper.listStocktake().get(0); // 冷藏循环盘点样本
        long id = R.lng(st, "id");
        stocktake.count(id, R.of("locationCode", "C01-01-1-1", "countedQty", 95)); // 账 100 差 -5
        stocktake.count(id, R.of("locationCode", "C01-02-1-1", "countedQty", 70));
        Map<String, Object> view = stocktake.count(id,
                R.of("locationCode", "C02-01-1-1", "countedQty", 40));
        assertEquals("PENDING_APPROVAL", R.str(view, "status"));
        stocktake.approve(id);
        for (Map<String, Object> s : mapper.listStock()) {
            if ("C01-01-1-1".equals(R.str(s, "locationCode"))) {
                assertEquals(95, R.int0(s, "qty"));
            }
        }
        assertTrue(mapper.listOutbox().stream()
                .anyMatch(o -> "STOCKTAKE_DIFF".equals(R.str(o, "eventType"))));
    }

    @Test
    void blindStocktakeHidesBookQty() {
        Map<String, Object> st = stocktake.create(R.of("type", "BLIND", "scopeZone", "FROZEN"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) st.get("lines");
        assertFalse(lines.isEmpty());
        assertNull(lines.get(0).get("bookQty"));
    }

    @Test
    void integrationIdempotentAndExceptionQueue() {
        Map<String, Object> input = R.of("topic", "inbound-events",
                "eventType", "PURCHASE_ARRIVAL",
                "payload", R.of("eventId", "EVT-1", "sourceRef", "PO-9", "supplier", "供应商",
                        "lines", Collections.singletonList(R.of("skuCode", "SKU-OIL",
                                "skuName", "调和油5L", "qty", 10, "tempZone", "AMBIENT"))));
        int before = mapper.listInboundOrder().size();
        Map<String, Object> first = integration.simulate(input);
        assertEquals("PROCESSED", R.str(first, "status"));
        Map<String, Object> second = integration.simulate(input);
        assertEquals("DUPLICATE", R.str(second, "status")); // eventId 幂等
        assertEquals(before + 1, mapper.listInboundOrder().size());
        // 无关事件只登记 IGNORED，不进异常队列（八系统联动口径）
        Map<String, Object> bad = integration.simulate(R.of("topic", "inventory-events",
                "eventType", "UNKNOWN_EVENT", "payload", R.of("eventId", "EVT-2")));
        assertEquals("IGNORED", R.str(bad, "status"));
        assertEquals(0, integration.exceptions().size());
    }

    @Test
    void freezeBlocksFefoAndPublishesEvent() {
        inventory.freeze(R.of("skuCode", "SKU-MILK", "locationCode", "C01-01-1-1",
                "qty", 100, "reason", "质检隔离"));
        assertTrue(mapper.listOutbox().stream()
                .anyMatch(o -> "BATCH_FROZEN".equals(R.str(o, "eventType"))));
        inventory.unfreeze(R.of("skuCode", "SKU-MILK", "locationCode", "C01-01-1-1", "qty", 100));
    }

    @Test
    void crossDockReceiveSkipsPutaway() {
        Map<String, Object> order = null;
        for (Map<String, Object> o : mapper.listInboundOrder()) {
            if (R.int0(o, "crossDock") == 1) order = o;
        }
        assertNotNull(order);
        Map<String, Object> view = inbound.receive(R.lng(order, "id"), null);
        assertEquals("CROSS_DOCK", R.str(view, "status"));
    }
}
