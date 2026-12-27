package com.sky.wms.service;

import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.domain.FefoAllocator;
import com.sky.wms.domain.TempZone;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * W0/W3/W4 读模型：库位列表与热力图、看板、效期预警、绩效、门户待办。
 * 全部由作业数据实时聚合（演示规模），不另建统计表防口径漂移。
 */
@Service
public class ReportService {
    private final WmsMapper mapper;
    private final WmsProperties properties;
    public ReportService(WmsMapper mapper, WmsProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }

    public List<Map<String, Object>> locations(String zone, String status, String keyword) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> loc : mapper.listLocation()) {
            if (zone != null && !zone.isEmpty() && !zone.equals(R.str(loc, "zone"))) continue;
            if (status != null && !status.isEmpty() && !status.equals(R.str(loc, "status"))) continue;
            if (keyword != null && !keyword.isEmpty()
                    && !R.str(loc, "code").contains(keyword)) continue;
            Map<String, Object> view = new LinkedHashMap<>(loc);
            view.put("zoneLabel", TempZone.label(R.str(loc, "zone")));
            view.put("occupancyRate", rate(R.int0(loc, "usedQty"), R.int0(loc, "capacityQty")));
            out.add(view);
        }
        return out;
    }

    /** 库位热力/占用：按温区×巷道聚合占用率，前端画热力格。 */
    public Map<String, Object> locationMap() {
        Map<String, Map<String, Object>> cells = new TreeMap<>();
        for (Map<String, Object> loc : mapper.listLocation()) {
            String key = R.str(loc, "zone") + "-" + R.int0(loc, "aisle");
            Map<String, Object> cell = cells.computeIfAbsent(key, k -> R.of(
                    "zone", R.str(loc, "zone"), "zoneLabel", TempZone.label(R.str(loc, "zone")),
                    "aisle", R.int0(loc, "aisle"), "locationCount", 0, "occupiedCount", 0,
                    "capacityQty", 0, "usedQty", 0));
            cell.put("locationCount", R.int0(cell, "locationCount") + 1);
            if ("OCCUPIED".equals(R.str(loc, "status"))) {
                cell.put("occupiedCount", R.int0(cell, "occupiedCount") + 1);
            }
            cell.put("capacityQty", R.int0(cell, "capacityQty") + R.int0(loc, "capacityQty"));
            cell.put("usedQty", R.int0(cell, "usedQty") + R.int0(loc, "usedQty"));
        }
        List<Map<String, Object>> heat = new ArrayList<>(cells.values());
        for (Map<String, Object> cell : heat) {
            cell.put("occupancyRate", rate(R.int0(cell, "usedQty"), R.int0(cell, "capacityQty")));
        }
        return R.of("warehouse", "中央仓", "cells", heat, "containers", mapper.listContainer());
    }

    public Map<String, Object> dashboard() {
        int pendingTasks = 0, pendingInbound = 0, pendingWaves = 0, shortageTasks = 0;
        for (Map<String, Object> t : mapper.listTask()) {
            if ("PENDING".equals(R.str(t, "status"))) pendingTasks++;
            if ("SHORTAGE".equals(R.str(t, "status"))) shortageTasks++;
        }
        for (Map<String, Object> o : mapper.listInboundOrder()) {
            if ("PENDING".equals(R.str(o, "status")) || "RECEIVED".equals(R.str(o, "status"))) {
                pendingInbound++;
            }
        }
        for (Map<String, Object> w : mapper.listWave()) {
            if (!"COMPLETED".equals(R.str(w, "status"))) pendingWaves++;
        }
        int occupied = 0;
        for (Map<String, Object> loc : mapper.listLocation()) {
            if ("OCCUPIED".equals(R.str(loc, "status"))) occupied++;
        }
        return R.of("locationTotal", mapper.listLocation().size(),
                "locationOccupied", occupied,
                "locationOccupancyRate", rate(occupied, mapper.listLocation().size()),
                "stockBatches", mapper.listStock().size(),
                "pendingTasks", pendingTasks, "shortageTasks", shortageTasks,
                "pendingInbound", pendingInbound, "activeWaves", pendingWaves,
                "expiryAlerts", expiryAlerts().size(),
                "pendingExceptions", countExceptions());
    }

    /** 效期预警：配置天数内到期（含过期）批次，FEFO 优先处理顺序。 */
    public List<Map<String, Object>> expiryAlerts() {
        int days = properties.getOps().getExpiryWarnDays();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : FefoAllocator.expiringWithin(
                mapper.listStock(), days, LocalDate.now())) {
            Map<String, Object> view = new LinkedHashMap<>(s);
            long remain = java.time.temporal.ChronoUnit.DAYS.between(
                    LocalDate.now(), LocalDate.parse(R.str(s, "expiryDate")));
            view.put("remainDays", remain);
            view.put("level", remain < 0 ? "EXPIRED" : remain <= 3 ? "URGENT" : "WARN");
            out.add(view);
        }
        return out;
    }

    /** W4 绩效：拣货效率/波次完成/盘点差异/库位利用/履约时长。 */
    public Map<String, Object> performance() {
        int pickDone = 0, pickQty = 0, taskDone = 0;
        long pickMinutes = 0;
        for (Map<String, Object> t : mapper.listTask()) {
            if (!"DONE".equals(R.str(t, "status"))) continue;
            taskDone++;
            if ("PICK".equals(R.str(t, "type"))) {
                pickDone++;
                pickQty += R.int0(t, "doneQty");
                pickMinutes += minutesBetween(R.str(t, "createdAt"), R.str(t, "doneAt"));
            }
        }
        int waveTotal = mapper.listWave().size(), waveDone = 0;
        long waveMinutes = 0;
        for (Map<String, Object> w : mapper.listWave()) {
            if ("COMPLETED".equals(R.str(w, "status"))) {
                waveDone++;
                waveMinutes += minutesBetween(R.str(w, "createdAt"), R.str(w, "completedAt"));
            }
        }
        int diffLines = 0, countedLines = 0;
        for (Map<String, Object> l : mapper.listStocktakeLine()) {
            if ("COUNTED".equals(R.str(l, "status"))) {
                countedLines++;
                if (R.int0(l, "diffQty") != 0) diffLines++;
            }
        }
        int occupied = 0, capacity = 0, used = 0;
        for (Map<String, Object> loc : mapper.listLocation()) {
            if ("OCCUPIED".equals(R.str(loc, "status"))) occupied++;
            capacity += R.int0(loc, "capacityQty");
            used += R.int0(loc, "usedQty");
        }
        long fulfillMinutes = 0;
        int fulfillCount = 0;
        for (Map<String, Object> o : mapper.listOutboundOrder()) {
            if (R.str(o, "handedOverAt") != null) {
                fulfillMinutes += minutesBetween(R.str(o, "createdAt"), R.str(o, "handedOverAt"));
                fulfillCount++;
            }
        }
        return R.of(
                "pickTaskDone", pickDone, "pickQty", pickQty,
                "pickQtyPerHour", pickMinutes > 0
                        ? Math.round(pickQty * 60.0 / pickMinutes * 10) / 10.0 : null,
                "taskDoneTotal", taskDone,
                "waveTotal", waveTotal, "waveCompleted", waveDone,
                "waveCompleteRate", rate(waveDone, waveTotal),
                "avgWaveMinutes", waveDone > 0 ? waveMinutes / waveDone : null,
                "stocktakeCountedLines", countedLines, "stocktakeDiffLines", diffLines,
                "stocktakeDiffRate", rate(diffLines, countedLines),
                "locationOccupancyRate", rate(occupied, mapper.listLocation().size()),
                "capacityUtilizationRate", rate(used, capacity),
                "avgFulfillMinutes", fulfillCount > 0 ? fulfillMinutes / fulfillCount : null);
    }

    /** 门户待办聚合：待收货/待上架/待拣货/待审批/效期/异常，带跳转路径。 */
    public List<Map<String, Object>> portalTodos() {
        List<Map<String, Object>> todos = new ArrayList<>();
        for (Map<String, Object> o : mapper.listInboundOrder()) {
            if ("PENDING".equals(R.str(o, "status"))) {
                todos.add(todo("INBOUND_RECEIVE", "待收货 " + R.str(o, "code"),
                        R.str(o, "sourceType") + " " + R.str(o, "sourceRef"), "/inbound"));
            } else if ("RECEIVED".equals(R.str(o, "status"))) {
                todos.add(todo("PUTAWAY", "待上架 " + R.str(o, "code"), "已收货待生成上架任务", "/inbound"));
            }
        }
        int pickPending = 0, shortage = 0;
        for (Map<String, Object> t : mapper.listTask()) {
            if ("PICK".equals(R.str(t, "type")) && "PENDING".equals(R.str(t, "status"))) pickPending++;
            if ("SHORTAGE".equals(R.str(t, "status"))) shortage++;
        }
        if (pickPending > 0) todos.add(todo("PICK", "待拣货任务 " + pickPending + " 个", "波次拣货", "/tasks"));
        if (shortage > 0) todos.add(todo("SHORTAGE", "缺货任务 " + shortage + " 个", "需补货或调整", "/tasks"));
        for (Map<String, Object> s : mapper.listStocktake()) {
            if ("PENDING_APPROVAL".equals(R.str(s, "status"))) {
                todos.add(todo("STOCKTAKE_APPROVE", "盘点待审批 " + R.str(s, "code"),
                        R.str(s, "type"), "/stocktakes"));
            }
        }
        int expiry = expiryAlerts().size();
        if (expiry > 0) todos.add(todo("EXPIRY", "效期预警 " + expiry + " 批次", "FEFO 优先出库", "/alerts"));
        int exceptions = countExceptions();
        if (exceptions > 0) {
            todos.add(todo("EXCEPTION", "集成异常 " + exceptions + " 条", "待重试处理", "/integration"));
        }
        return todos;
    }

    private Map<String, Object> todo(String type, String title, String detail, String path) {
        return R.of("type", type, "title", title, "detail", detail, "path", path,
                "createdAt", ServiceSupport.now());
    }

    private int countExceptions() {
        int n = 0;
        for (Map<String, Object> e : mapper.listExceptionQueue()) {
            if ("PENDING".equals(R.str(e, "status"))) n++;
        }
        return n;
    }

    private static double rate(int part, int total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }

    private static long minutesBetween(String from, String to) {
        if (from == null || to == null) return 0;
        try {
            DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            return Math.max(0, java.time.Duration.between(
                    LocalDateTime.parse(from, f), LocalDateTime.parse(to, f)).toMinutes());
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
