package com.sky.wms.domain;

import com.sky.wms.common.BizException;
import com.sky.wms.common.R;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** 领域纯逻辑单测：上架策略/波次组单/拣货路径/FEFO/状态机。 */
class WmsDomainTest {

    private Map<String, Object> loc(String code, String zone, int aisle, int rack,
                                    String status, int used, String turnover) {
        return R.of("code", code, "zone", zone, "aisle", aisle, "rack", rack, "levelNo", 1,
                "positionNo", 1, "capacityQty", 200, "usedQty", used, "status", status,
                "abcClass", "A", "turnoverZone", turnover, "posX", aisle * 6, "posY", rack * 4);
    }

    @Test
    void putawayPrefersSameSkuAndRespectsZoneAndLock() {
        List<Map<String, Object>> locations = Arrays.asList(
                loc("A01-01-1-1", "AMBIENT", 1, 1, "OCCUPIED", 50, "FAST"),
                loc("A01-02-1-1", "AMBIENT", 1, 2, "EMPTY", 0, "FAST"),
                loc("C01-01-1-1", "CHILLED", 1, 1, "EMPTY", 0, "FAST"),
                loc("A01-03-1-1", "AMBIENT", 1, 3, "LOCKED", 0, "FAST"));
        List<Map<String, Object>> stocks = Collections.singletonList(
                R.of("skuCode", "SKU-RICE", "locationCode", "A01-01-1-1", "qty", 50));
        String best = PutawayStrategy.bestCode(locations, stocks, "SKU-RICE", "AMBIENT", 10, "A");
        assertEquals("A01-01-1-1", best); // 同品集中优先于空位
        // 冷藏品只能进冷藏区
        assertEquals("C01-01-1-1",
                PutawayStrategy.bestCode(locations, stocks, "SKU-MILK", "CHILLED", 10, "A"));
        // 容量不足无推荐
        assertNull(PutawayStrategy.bestCode(locations, stocks, "SKU-RICE", "AMBIENT", 999, "A"));
    }

    @Test
    void waveGroupingByRouteAndSlotWithCap() {
        List<Map<String, Object>> orders = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            orders.add(R.of("code", "OUT-" + i, "storeCode", "S00" + i,
                    "routeCode", "R1", "timeSlot", "06:00"));
        }
        orders.add(R.of("code", "OUT-4", "storeCode", "S004", "routeCode", "R2", "timeSlot", "06:00"));
        orders.add(R.of("code", "OUT-5", "storeCode", "S001", "routeCode", "R1", "timeSlot", "14:00"));
        List<List<Map<String, Object>>> waves = WavePlanner.group(orders, 2);
        assertEquals(4, waves.size()); // R1/06 拆 2 波 + R2/06 + R1/14
        assertEquals(2, waves.get(0).size());
    }

    @Test
    void pickPathChoosesShorterOfSShapeAndNearest() {
        List<Map<String, Object>> points = Arrays.asList(
                loc("A02-05-1-1", "AMBIENT", 2, 5, "OCCUPIED", 10, "NORMAL"),
                loc("A01-01-1-1", "AMBIENT", 1, 1, "OCCUPIED", 10, "FAST"),
                loc("A01-05-1-1", "AMBIENT", 1, 5, "OCCUPIED", 10, "FAST"),
                loc("A02-01-1-1", "AMBIENT", 2, 1, "OCCUPIED", 10, "NORMAL"));
        PickPathOptimizer.Result result = PickPathOptimizer.optimize(points);
        assertEquals(4, result.ordered.size());
        double sDist = PickPathOptimizer.distance(PickPathOptimizer.sShape(points));
        double nDist = PickPathOptimizer.distance(PickPathOptimizer.nearestNeighbor(points));
        assertEquals(Math.min(sDist, nDist), result.distance, 0.001);
        // S 型：巷道1升序、巷道2降序（蛇形不回头）
        List<Map<String, Object>> s = PickPathOptimizer.sShape(points);
        assertEquals("A01-01-1-1", R.str(s.get(0), "code"));
        assertEquals("A02-05-1-1", R.str(s.get(2), "code"));
    }

    @Test
    void fefoAllocatesEarliestExpirySkippingFrozenAndExpired() {
        LocalDate today = LocalDate.of(2026, 12, 27);
        List<Map<String, Object>> stocks = Arrays.asList(
                R.of("skuCode", "SKU-MILK", "batchNo", "B2", "expiryDate", "2027-01-05",
                        "locationCode", "C01-01-1-2", "qty", 100, "frozenQty", 0),
                R.of("skuCode", "SKU-MILK", "batchNo", "B1", "expiryDate", "2026-12-30",
                        "locationCode", "C01-01-1-1", "qty", 50, "frozenQty", 20),
                R.of("skuCode", "SKU-MILK", "batchNo", "B0", "expiryDate", "2026-12-20",
                        "locationCode", "C01-02-1-1", "qty", 80, "frozenQty", 0));
        FefoAllocator.Result r = FefoAllocator.allocate(stocks, "SKU-MILK", 60, today);
        assertEquals(0, r.shortage);
        assertEquals("B1", R.str(r.allocations.get(0).stock, "batchNo")); // 先到期先出
        assertEquals(30, r.allocations.get(0).qty); // 冻结 20 不可分配
        assertEquals(30, r.allocations.get(1).qty);
        // 过期批次不参与，需求超可用记缺货
        FefoAllocator.Result r2 = FefoAllocator.allocate(stocks, "SKU-MILK", 500, today);
        assertEquals(500 - 130, r2.shortage);
    }

    @Test
    void stateMachineRejectsIllegalTransition() {
        assertTrue(StateMachine.can("WAVE", "CREATED", "RELEASED"));
        assertFalse(StateMachine.can("WAVE", "CREATED", "COMPLETED"));
        assertThrows(BizException.class,
                () -> StateMachine.require("STOCKTAKE", "COUNTING", "APPROVED", "盘点单"));
        assertThrows(BizException.class,
                () -> StateMachine.require("TASK", "DONE", "DONE2", "任务"));
    }
}
