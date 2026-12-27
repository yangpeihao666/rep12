package com.sky.wms.mapper;

import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.PasswordHasher;
import com.sky.wms.common.R;
import com.sky.wms.domain.TempZone;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * demo 种子：中央仓三温区 204 库位、批次库存、容器、入库/出库/波次/盘点样本。
 * 演示账号 admin/operator/viewer 口令 Wms@123456（上线必改，prod 不种演示账号）。
 * 日期相对今天生成，效期预警/波次样本任何一天打开都成立。
 */
public final class DemoSeed {
    private DemoSeed() {}

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static void seed(WmsMapper m) {
        LocalDate today = LocalDate.now();
        String now = LocalDateTime.now().format(TS);
        seedUsers(m);
        List<Map<String, Object>> locations = seedLocations(m);
        seedContainers(m);
        seedStock(m, today);
        seedInbound(m, today, now);
        seedOutboundAndWave(m, now);
        seedStocktake(m, now);
        // 库位占用按库存回填（usedQty/status 与 stock 一致，热力图可信）
        for (Map<String, Object> loc : locations) {
            int used = 0;
            for (Map<String, Object> s : m.listStock()) {
                if (R.str(loc, "code").equals(R.str(s, "locationCode"))) used += R.int0(s, "qty");
            }
            if (used > 0 && !"LOCKED".equals(R.str(loc, "status"))
                    && !"FROZEN".equals(R.str(loc, "status"))) {
                loc.put("usedQty", used);
                loc.put("status", "OCCUPIED");
                m.updateLocation(loc);
            }
        }
    }

    private static void seedUsers(WmsMapper m) {
        byte[] salt = "sky-wms-demo-salt".getBytes(StandardCharsets.UTF_8);
        String hash = PasswordHasher.hashWithSalt("Wms@123456", salt);
        m.insertUser(R.of("id", m.nextId(), "username", "admin", "passwordHash", hash,
                "displayName", "仓库管理员", "role", CurrentUser.ROLE_ADMIN, "status", "ENABLED"));
        m.insertUser(R.of("id", m.nextId(), "username", "operator", "passwordHash", hash,
                "displayName", "仓储作业员", "role", CurrentUser.ROLE_OPERATOR, "status", "ENABLED"));
        m.insertUser(R.of("id", m.nextId(), "username", "viewer", "passwordHash", hash,
                "displayName", "只读访客", "role", CurrentUser.ROLE_VIEWER, "status", "ENABLED"));
    }

    /** 库位编码：温区前缀-巷道-货架-层-位，如 A01-03-2-1（常温）/ C01..（冷藏）/ F01..（冷冻）。 */
    private static List<Map<String, Object>> seedLocations(WmsMapper m) {
        List<Map<String, Object>> out = new ArrayList<>();
        // 常温 4 巷道×5 架×3 层×2 位=120，冷藏 2×4×3×2=48，冷冻 2×3×3×2=36，合计 204
        out.addAll(zoneLocations(m, TempZone.AMBIENT, "A", 4, 5));
        out.addAll(zoneLocations(m, TempZone.CHILLED, "C", 2, 4));
        out.addAll(zoneLocations(m, TempZone.FROZEN, "F", 2, 3));
        // 样本状态：1 锁定（维修）、1 冻结（质检隔离），演示状态过滤
        Map<String, Object> locked = out.get(10);
        locked.put("status", "LOCKED");
        m.updateLocation(locked);
        Map<String, Object> frozen = out.get(130);
        frozen.put("status", "FROZEN");
        m.updateLocation(frozen);
        return out;
    }

    private static List<Map<String, Object>> zoneLocations(WmsMapper m, String zone,
                                                           String prefix, int aisles, int racks) {
        List<Map<String, Object>> out = new ArrayList<>();
        int zoneOffsetX = TempZone.AMBIENT.equals(zone) ? 0 : TempZone.CHILLED.equals(zone) ? 60 : 100;
        for (int aisle = 1; aisle <= aisles; aisle++) {
            for (int rack = 1; rack <= racks; rack++) {
                for (int level = 1; level <= 3; level++) {
                    for (int pos = 1; pos <= 2; pos++) {
                        String code = String.format("%s%02d-%02d-%d-%d", prefix, aisle, rack, level, pos);
                        // ABC/周转分区：近月台（巷道小、层低）FAST/A，中段 B，远端 SLOW/C
                        String abc = aisle == 1 && level <= 2 ? "A" : aisle >= aisles ? "C" : "B";
                        String turnover = "A".equals(abc) ? "FAST" : "C".equals(abc) ? "SLOW" : "NORMAL";
                        Map<String, Object> loc = R.of("id", m.nextId(), "code", code,
                                "warehouse", "中央仓", "zone", zone, "aisle", aisle, "rack", rack,
                                "levelNo", level, "positionNo", pos, "capacityQty", 200,
                                "loadKg", 500, "usedQty", 0, "status", "EMPTY",
                                "abcClass", abc, "turnoverZone", turnover,
                                "posX", zoneOffsetX + aisle * 6, "posY", rack * 4 + pos);
                        m.insertLocation(loc);
                        out.add(loc);
                    }
                }
            }
        }
        return out;
    }

    private static void seedContainers(WmsMapper m) {
        for (int i = 1; i <= 12; i++) {
            m.insertContainer(R.of("id", m.nextId(), "code", String.format("TOTE-%03d", i),
                    "type", "TOTE", "status", i <= 8 ? "IN_USE" : "IDLE",
                    "locationCode", i <= 8 ? "A01-01-1-1" : null, "skuCode", null, "qty", 0));
        }
        for (int i = 1; i <= 8; i++) {
            m.insertContainer(R.of("id", m.nextId(), "code", String.format("PALLET-%03d", i),
                    "type", "PALLET", "status", i <= 5 ? "IN_USE" : "IDLE",
                    "locationCode", i <= 5 ? "A01-02-1-1" : null, "skuCode", null, "qty", 0));
        }
    }

    /** 批次库存：含临期（3 天）、冻结量、过期样本，FEFO/效期预警可演示。 */
    private static void seedStock(WmsMapper m, LocalDate today) {
        stock(m, "SKU-RICE", "东北大米10kg", "B" + today.minusDays(20), today.plusDays(160), "A01-01-1-1", TempZone.AMBIENT, 120, 0, "A");
        stock(m, "SKU-RICE", "东北大米10kg", "B" + today.minusDays(5), today.plusDays(175), "A01-01-1-2", TempZone.AMBIENT, 80, 0, "A");
        stock(m, "SKU-OIL", "调和油5L", "B" + today.minusDays(30), today.plusDays(300), "A01-02-1-1", TempZone.AMBIENT, 90, 10, "A");
        stock(m, "SKU-FLOUR", "高筋面粉25kg", "B" + today.minusDays(10), today.plusDays(80), "A02-01-1-1", TempZone.AMBIENT, 60, 0, "B");
        stock(m, "SKU-SAUCE", "生抽1.8L", "B" + today.minusDays(15), today.plusDays(200), "A02-02-2-1", TempZone.AMBIENT, 150, 0, "B");
        stock(m, "SKU-MILK", "鲜牛奶1L", "B" + today.minusDays(2), today.plusDays(3), "C01-01-1-1", TempZone.CHILLED, 100, 0, "A");
        stock(m, "SKU-MILK", "鲜牛奶1L", "B" + today, today.plusDays(6), "C01-01-1-2", TempZone.CHILLED, 120, 0, "A");
        stock(m, "SKU-EGG", "鸡蛋30枚", "B" + today.minusDays(3), today.plusDays(12), "C01-02-1-1", TempZone.CHILLED, 70, 0, "A");
        stock(m, "SKU-VEG", "净菜拼盘", "B" + today.minusDays(1), today.plusDays(2), "C02-01-1-1", TempZone.CHILLED, 40, 0, "B");
        stock(m, "SKU-CHICKEN", "冷冻鸡腿肉", "B" + today.minusDays(40), today.plusDays(140), "F01-01-1-1", TempZone.FROZEN, 110, 0, "A");
        stock(m, "SKU-BEEF", "冷冻牛肉卷", "B" + today.minusDays(25), today.plusDays(95), "F01-02-1-1", TempZone.FROZEN, 65, 0, "B");
        stock(m, "SKU-DUMPLING", "速冻水饺", "B" + today.minusDays(60), today.minusDays(1), "F02-01-1-1", TempZone.FROZEN, 30, 0, "C");
    }

    private static void stock(WmsMapper m, String sku, String name, String batch, LocalDate expiry,
                              String location, String zone, int qty, int frozen, String abc) {
        m.insertStock(R.of("id", m.nextId(), "skuCode", sku, "skuName", name, "batchNo", batch,
                "expiryDate", expiry.toString(), "locationCode", location, "zone", zone,
                "qty", qty, "frozenQty", frozen, "abcClass", abc, "tempZone", zone));
    }

    private static void seedInbound(WmsMapper m, LocalDate today, String now) {
        // ERP 采购到货：待收货
        long id1 = m.nextId();
        m.insertInboundOrder(R.of("id", id1, "code", "IN-1001", "sourceType", "ERP_PURCHASE",
                "sourceRef", "PO-2026-001", "supplier", "粮油供应商", "status", "PENDING",
                "crossDock", 0, "createdAt", now, "receivedAt", null));
        inboundLine(m, id1, "SKU-RICE", "东北大米10kg", 100, today.plusDays(180), TempZone.AMBIENT, "A");
        inboundLine(m, id1, "SKU-OIL", "调和油5L", 60, today.plusDays(320), TempZone.AMBIENT, "A");
        // MES 完工入库：已收货待上架（带推荐库位）
        long id2 = m.nextId();
        m.insertInboundOrder(R.of("id", id2, "code", "IN-1002", "sourceType", "MES_FINISHED",
                "sourceRef", "MO-2026-008", "supplier", "中央厨房", "status", "RECEIVED",
                "crossDock", 0, "createdAt", now, "receivedAt", now));
        long line2 = inboundLine(m, id2, "SKU-VEG", "净菜拼盘", 50, today.plusDays(4), TempZone.CHILLED, "B");
        Map<String, Object> l2 = findLine(m, line2);
        l2.put("receivedQty", 50);
        l2.put("qcStatus", "PASS");
        l2.put("recommendedLocation", "C02-01-1-1");
        m.updateInboundLine(l2);
        // cross-dock 越库样本：收货后直转集货不上架
        long id3 = m.nextId();
        m.insertInboundOrder(R.of("id", id3, "code", "IN-1003", "sourceType", "ERP_PURCHASE",
                "sourceRef", "PO-2026-002", "supplier", "乳品供应商", "status", "PENDING",
                "crossDock", 1, "createdAt", now, "receivedAt", null));
        inboundLine(m, id3, "SKU-MILK", "鲜牛奶1L", 80, today.plusDays(7), TempZone.CHILLED, "A");
    }

    private static long inboundLine(WmsMapper m, long orderId, String sku, String name, int qty,
                                    LocalDate expiry, String zone, String abc) {
        long id = m.nextId();
        m.insertInboundLine(R.of("id", id, "orderId", orderId, "skuCode", sku, "skuName", name,
                "qty", qty, "receivedQty", 0, "batchNo", "B" + LocalDate.now(),
                "expiryDate", expiry.toString(), "tempZone", zone, "qcStatus", "PENDING",
                "recommendedLocation", null, "putawayQty", 0, "abcClass", abc));
        return id;
    }

    private static Map<String, Object> findLine(WmsMapper m, long id) {
        for (Map<String, Object> l : m.listInboundLine()) {
            if (R.lng(l, "id") == id) return l;
        }
        throw new IllegalStateException("seed line missing");
    }

    /** 出库样本：两条线路×两时段待组波 + 一波已下发带拣货任务（路径已排序）。 */
    private static void seedOutboundAndWave(WmsMapper m, String now) {
        outbound(m, "OUT-2001", "S001", "赤羽店", "R1", "06:00", "PENDING", null, now,
                new Object[][]{{"SKU-RICE", "东北大米10kg", 30, TempZone.AMBIENT},
                        {"SKU-MILK", "鲜牛奶1L", 40, TempZone.CHILLED}});
        outbound(m, "OUT-2002", "S002", "池袋店", "R1", "06:00", "PENDING", null, now,
                new Object[][]{{"SKU-OIL", "调和油5L", 20, TempZone.AMBIENT},
                        {"SKU-EGG", "鸡蛋30枚", 15, TempZone.CHILLED}});
        outbound(m, "OUT-2003", "S003", "新宿店", "R2", "06:00", "PENDING", null, now,
                new Object[][]{{"SKU-CHICKEN", "冷冻鸡腿肉", 50, TempZone.FROZEN}});
        outbound(m, "OUT-2004", "S001", "赤羽店", "R1", "14:00", "PENDING", null, now,
                new Object[][]{{"SKU-SAUCE", "生抽1.8L", 12, TempZone.AMBIENT}});
        // 已下发波次样本
        long waveId = m.nextId();
        m.insertWave(R.of("id", waveId, "code", "WAVE-3001", "routeCode", "R1", "timeSlot", "06:00",
                "status", "RELEASED", "orderCount", 1, "taskCount", 2,
                "createdAt", now, "releasedAt", now, "completedAt", null));
        long outId = outbound(m, "OUT-2000", "S004", "上野店", "R1", "06:00", "WAVED", waveId, now,
                new Object[][]{{"SKU-RICE", "东北大米10kg", 24, TempZone.AMBIENT},
                        {"SKU-MILK", "鲜牛奶1L", 20, TempZone.CHILLED}});
        task(m, "TASK-PICK-1", "PICK", "SKU-RICE", "东北大米10kg", 24,
                "A01-01-1-1", null, "OUTBOUND", outId, 1, now);
        task(m, "TASK-PICK-2", "PICK", "SKU-MILK", "鲜牛奶1L", 20,
                "C01-01-1-1", null, "OUTBOUND", outId, 2, now);
    }

    private static long outbound(WmsMapper m, String code, String store, String storeName,
                                 String route, String slot, String status, Long waveId, String now,
                                 Object[][] lines) {
        long id = m.nextId();
        m.insertOutboundOrder(R.of("id", id, "code", code, "storeCode", store, "storeName", storeName,
                "routeCode", route, "timeSlot", slot, "status", status, "waveId", waveId,
                "createdAt", now, "packedAt", null, "handedOverAt", null));
        for (Object[] l : lines) {
            int qty = (Integer) l[2];
            m.insertOutboundLine(R.of("id", m.nextId(), "orderId", id, "skuCode", l[0],
                    "skuName", l[1], "qty", qty, "pickedQty", 0,
                    "pickType", qty >= 24 ? "WHOLE_CASE" : "SPLIT", "tempZone", l[3]));
        }
        return id;
    }

    private static void task(WmsMapper m, String code, String type, String sku, String name, int qty,
                             String from, String to, String refType, long refId, int seq, String now) {
        m.insertTask(R.of("id", m.nextId(), "code", code, "type", type, "status", "PENDING",
                "skuCode", sku, "skuName", name, "qty", qty, "doneQty", 0,
                "fromLocation", from, "toLocation", to, "batchNo", null, "expiryDate", null,
                "refType", refType, "refId", refId, "assignee", "operator", "pathSeq", seq,
                "scanCode", null, "createdAt", now, "doneAt", null, "remark", null));
    }

    private static void seedStocktake(WmsMapper m, String now) {
        long id = m.nextId();
        m.insertStocktake(R.of("id", id, "code", "ST-4001", "type", "CYCLE", "status", "COUNTING",
                "scopeZone", TempZone.CHILLED, "createdAt", now, "approvedBy", null, "approvedAt", null));
        stocktakeLine(m, id, "C01-01-1-1", "SKU-MILK", 100);
        stocktakeLine(m, id, "C01-02-1-1", "SKU-EGG", 70);
        stocktakeLine(m, id, "C02-01-1-1", "SKU-VEG", 40);
    }

    private static void stocktakeLine(WmsMapper m, long stocktakeId, String location,
                                      String sku, int bookQty) {
        m.insertStocktakeLine(R.of("id", m.nextId(), "stocktakeId", stocktakeId,
                "locationCode", location, "skuCode", sku, "batchNo", null,
                "bookQty", bookQty, "countedQty", null, "diffQty", null, "status", "PENDING"));
    }
}
