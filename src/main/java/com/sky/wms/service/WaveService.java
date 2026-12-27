package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.R;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.domain.FefoAllocator;
import com.sky.wms.domain.PickPathOptimizer;
import com.sky.wms.domain.StateMachine;
import com.sky.wms.domain.WavePlanner;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * W2 出库：波次按门店线路+时段组波、整箱/拆零拣货任务、FEFO 分配、
 * S 型/最近邻路径优化、复核称重打包贴标、集货交接 TMS。
 */
@Service
public class WaveService {
    private final WmsMapper mapper;
    private final OutboxService outbox;
    private final WmsProperties properties;
    public WaveService(WmsMapper mapper, OutboxService outbox, WmsProperties properties) {
        this.mapper = mapper; this.outbox = outbox; this.properties = properties;
    }

    public List<Map<String, Object>> listWaves() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> w : mapper.listWave()) out.add(withOrders(w));
        return out;
    }

    public Map<String, Object> withOrders(Map<String, Object> wave) {
        Map<String, Object> view = new LinkedHashMap<>(wave);
        List<Map<String, Object>> orders = new ArrayList<>();
        for (Map<String, Object> o : mapper.listOutboundOrder()) {
            if (Objects.equals(R.lng(o, "waveId"), R.lng(wave, "id"))) orders.add(o);
        }
        view.put("orders", orders);
        return view;
    }

    /** 组波：PENDING 出库单按线路+时段分组（超上限拆波），订单转 WAVED。 */
    public List<Map<String, Object>> generate() {
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Map<String, Object> o : mapper.listOutboundOrder()) {
            if ("PENDING".equals(R.str(o, "status"))) pending.add(o);
        }
        if (pending.isEmpty()) throw new BizException("无待组波出库单");
        List<List<Map<String, Object>>> groups =
                WavePlanner.group(pending, properties.getOps().getWaveMaxOrders());
        List<Map<String, Object>> waves = new ArrayList<>();
        for (List<Map<String, Object>> group : groups) {
            long waveId = mapper.nextId();
            Map<String, Object> wave = R.of("id", waveId, "code", ServiceSupport.code("WAVE"),
                    "routeCode", R.str(group.get(0), "routeCode"),
                    "timeSlot", R.str(group.get(0), "timeSlot"), "status", "CREATED",
                    "orderCount", group.size(), "taskCount", 0,
                    "createdAt", ServiceSupport.now(), "releasedAt", null, "completedAt", null);
            mapper.insertWave(wave);
            for (Map<String, Object> o : group) {
                StateMachine.require("OUTBOUND", R.str(o, "status"), "WAVED", "出库单");
                o.put("status", "WAVED");
                o.put("waveId", waveId);
                mapper.updateOutboundOrder(o);
            }
            waves.add(withOrders(wave));
        }
        return waves;
    }

    /**
     * 下发波次：每行按 FEFO 分配批次生成拣货任务（整箱/拆零按阈值），
     * 任务按拣货路径优化排序（pathSeq），缺货量记任务 remark 并置订单 SHORTAGE 风险。
     */
    public Map<String, Object> release(long id) {
        Map<String, Object> wave = ServiceSupport.byId(mapper.listWave(), id, "波次");
        StateMachine.require("WAVE", R.str(wave, "status"), "RELEASED", "波次");
        List<Map<String, Object>> draftTasks = new ArrayList<>();
        for (Map<String, Object> order : ordersOf(id)) {
            for (Map<String, Object> line : linesOf(R.lng(order, "id"))) {
                int need = R.int0(line, "qty") - R.int0(line, "pickedQty");
                if (need <= 0) continue;
                FefoAllocator.Result alloc = FefoAllocator.allocate(
                        mapper.listStock(), R.str(line, "skuCode"), need, LocalDate.now());
                for (FefoAllocator.Allocation a : alloc.allocations) {
                    draftTasks.add(R.of("id", mapper.nextId(),
                            "code", ServiceSupport.code("TASK-PICK"), "type", "PICK",
                            "status", "PENDING", "skuCode", R.str(line, "skuCode"),
                            "skuName", R.str(line, "skuName"), "qty", a.qty, "doneQty", 0,
                            "fromLocation", R.str(a.stock, "locationCode"), "toLocation", "COLLECTION",
                            "batchNo", R.str(a.stock, "batchNo"),
                            "expiryDate", R.str(a.stock, "expiryDate"),
                            "refType", "OUTBOUND_LINE", "refId", R.lng(line, "id"),
                            "assignee", "operator", "pathSeq", 0, "scanCode", null,
                            "createdAt", ServiceSupport.now(), "doneAt", null,
                            "remark", (need >= properties.getOps().getWholeCaseThreshold()
                                    ? "整箱拣货" : "拆零拣货") + " FEFO批次" + R.str(a.stock, "batchNo")));
                }
                if (alloc.shortage > 0) {
                    draftTasks.add(R.of("id", mapper.nextId(),
                            "code", ServiceSupport.code("TASK-PICK"), "type", "PICK",
                            "status", "SHORTAGE", "skuCode", R.str(line, "skuCode"),
                            "skuName", R.str(line, "skuName"), "qty", alloc.shortage, "doneQty", 0,
                            "fromLocation", null, "toLocation", "COLLECTION",
                            "batchNo", null, "expiryDate", null,
                            "refType", "OUTBOUND_LINE", "refId", R.lng(line, "id"),
                            "assignee", "operator", "pathSeq", 0, "scanCode", null,
                            "createdAt", ServiceSupport.now(), "doneAt", null,
                            "remark", "FEFO可用库存不足，缺货" + alloc.shortage));
                }
            }
            order.put("status", "PICKING");
            mapper.updateOutboundOrder(order);
        }
        // 路径优化：任务挂库位坐标后排序写 pathSeq
        Map<String, Map<String, Object>> locByCode = new HashMap<>();
        for (Map<String, Object> loc : mapper.listLocation()) locByCode.put(R.str(loc, "code"), loc);
        List<Map<String, Object>> points = new ArrayList<>();
        Map<String, Map<String, Object>> pointTask = new HashMap<>();
        for (Map<String, Object> t : draftTasks) {
            Map<String, Object> loc = locByCode.get(R.str(t, "fromLocation"));
            if (loc != null) {
                Map<String, Object> point = new LinkedHashMap<>(loc);
                point.put("taskCode", R.str(t, "code"));
                points.add(point);
                pointTask.put(R.str(t, "code"), t);
            }
        }
        PickPathOptimizer.Result path = PickPathOptimizer.optimize(points);
        int seq = 1;
        for (Map<String, Object> p : path.ordered) {
            Map<String, Object> t = pointTask.get(R.str(p, "taskCode"));
            t.put("pathSeq", seq++);
            t.put("remark", R.str(t, "remark") + " 路径" + path.method);
        }
        for (Map<String, Object> t : draftTasks) {
            if (R.int0(t, "pathSeq") == 0) t.put("pathSeq", seq++);
            mapper.insertTask(t);
        }
        wave.put("status", "RELEASED");
        wave.put("releasedAt", ServiceSupport.now());
        wave.put("taskCount", draftTasks.size());
        mapper.updateWave(wave);
        Map<String, Object> view = withOrders(wave);
        view.put("tasks", draftTasks);
        view.put("pathMethod", path.method);
        view.put("pathDistance", Math.round(path.distance * 10) / 10.0);
        return view;
    }

    /**
     * 波次完成：拣货任务须全部 DONE/SHORTAGE；复核称重（weightKg 可传）+打包贴标
     * （生成箱标码）+集货交接 TMS，发 PICKING_COMPLETED 与 COLLECTION_COMPLETED。
     */
    public Map<String, Object> complete(long id, Map<String, Object> input) {
        Map<String, Object> wave = ServiceSupport.byId(mapper.listWave(), id, "波次");
        StateMachine.require("WAVE", R.str(wave, "status"), "COMPLETED", "波次");
        List<Map<String, Object>> orders = ordersOf(id);
        Set<Long> lineIds = new HashSet<>();
        for (Map<String, Object> o : orders) {
            for (Map<String, Object> l : linesOf(R.lng(o, "id"))) lineIds.add(R.lng(l, "id"));
        }
        for (Map<String, Object> t : mapper.listTask()) {
            if ("PICK".equals(R.str(t, "type")) && lineIds.contains(R.lng(t, "refId"))
                    && !"DONE".equals(R.str(t, "status")) && !"SHORTAGE".equals(R.str(t, "status"))) {
                throw new BizException("仍有未完成拣货任务：" + R.str(t, "code"));
            }
        }
        List<Map<String, Object>> labels = new ArrayList<>();
        for (Map<String, Object> order : orders) {
            boolean shortage = false;
            for (Map<String, Object> l : linesOf(R.lng(order, "id"))) {
                if (R.int0(l, "pickedQty") < R.int0(l, "qty")) shortage = true;
            }
            String label = ServiceSupport.code("BOX");
            labels.add(R.of("orderCode", R.str(order, "code"), "storeCode", R.str(order, "storeCode"),
                    "labelCode", label,
                    "weightKg", input == null ? null : input.get("weightKg"),
                    "shortage", shortage));
            order.put("packedAt", ServiceSupport.now());
            order.put("handedOverAt", ServiceSupport.now());
            order.put("status", "HANDED_OVER"); // 复核打包后集货交接 TMS
            mapper.updateOutboundOrder(order);
        }
        wave.put("status", "COMPLETED");
        wave.put("completedAt", ServiceSupport.now());
        mapper.updateWave(wave);
        // 拣货明细化：已完成拣货任务逐行（物料/批次/数量/库位）供 ERP 逐行
        // 校验补预留（防双记：出库记账仍在 ERP 发货/门店收货确认）
        List<Map<String, Object>> pickLines = new ArrayList<>();
        for (Map<String, Object> t : mapper.listTask()) {
            if ("PICK".equals(R.str(t, "type")) && lineIds.contains(R.lng(t, "refId"))
                    && "DONE".equals(R.str(t, "status")) && R.int0(t, "doneQty") > 0) {
                pickLines.add(R.of("itemCode", R.str(t, "skuCode"),
                        "skuCode", R.str(t, "skuCode"), "skuName", R.str(t, "skuName"),
                        "batchNo", R.str(t, "batchNo"),
                        "quantity", String.valueOf(R.int0(t, "doneQty")),
                        "locationCode", R.str(t, "fromLocation")));
            }
        }
        outbox.publish("PICKING_COMPLETED", R.str(wave, "code"),
                R.of("waveCode", R.str(wave, "code"), "waveNo", R.str(wave, "code"),
                        "warehouseCode", properties.getOps().getWarehouseCode(),
                        "routeCode", R.str(wave, "routeCode"), "orderCount", orders.size(),
                        "items", pickLines, "lines", pickLines));
        // 集货完成按出库单逐单发：payload 顶层带 storeCode 与配送单关联键
        // （sourceRef/requisitionNumber/outboundCode），TMS 据此建配送单
        for (Map<String, Object> order : orders) {
            List<Map<String, Object>> orderLines = new ArrayList<>();
            int totalQty = 0;
            Set<String> zones = new LinkedHashSet<>();
            for (Map<String, Object> l : linesOf(R.lng(order, "id"))) {
                int picked = R.int0(l, "pickedQty");
                totalQty += picked;
                zones.add(R.str(l, "tempZone"));
                orderLines.add(R.of("itemCode", R.str(l, "skuCode"),
                        "skuCode", R.str(l, "skuCode"), "skuName", R.str(l, "skuName"),
                        "quantity", String.valueOf(picked),
                        "tempZone", R.str(l, "tempZone")));
            }
            String sourceRef = R.str(order, "sourceRef") != null
                    ? R.str(order, "sourceRef") : R.str(order, "code");
            outbox.publish("COLLECTION_COMPLETED", sourceRef,
                    R.of("waveCode", R.str(wave, "code"),
                            "collectionCode", R.str(order, "code"),
                            "outboundCode", R.str(order, "code"),
                            "storeCode", R.str(order, "storeCode"),
                            "storeName", R.str(order, "storeName"),
                            "sourceRef", sourceRef,
                            "requisitionNumber", R.str(order, "requisitionNumber"),
                            "deliveryDate", R.str(order, "deliveryDate") != null
                                    ? R.str(order, "deliveryDate")
                                    : LocalDate.now().toString(),
                            "routeCode", R.str(wave, "routeCode"),
                            "timeSlot", R.str(wave, "timeSlot"),
                            "totalQty", String.valueOf(totalQty),
                            "totalWeightKg", input == null ? null
                                    : String.valueOf(input.get("weightKg")),
                            "zones", new ArrayList<>(zones),
                            "labels", labels, "lines", orderLines,
                            "operator", CurrentUser.get().getUsername()));
        }
        Map<String, Object> view = withOrders(wave);
        view.put("labels", labels);
        return view;
    }

    public List<Map<String, Object>> ordersOf(long waveId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> o : mapper.listOutboundOrder()) {
            if (Objects.equals(R.lng(o, "waveId"), waveId)) out.add(o);
        }
        return out;
    }

    public List<Map<String, Object>> linesOf(long orderId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> l : mapper.listOutboundLine()) {
            if (Objects.equals(R.lng(l, "orderId"), orderId)) out.add(l);
        }
        return out;
    }

    /** 建出库单（集成订货指令共用）。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> createOutbound(Map<String, Object> input) {
        Object linesObj = input.get("lines");
        if (!(linesObj instanceof List) || ((List<?>) linesObj).isEmpty()) {
            throw new BizException("出库明细 lines 不能为空");
        }
        long id = mapper.nextId();
        Map<String, Object> order = R.of("id", id,
                "code", R.str(input, "code") != null ? R.str(input, "code") : ServiceSupport.code("OUT"),
                "storeCode", R.requireText(input, "storeCode", "门店"),
                "storeName", R.str(input, "storeName"),
                "routeCode", R.str(input, "routeCode") != null ? R.str(input, "routeCode") : "R1",
                "timeSlot", R.str(input, "timeSlot") != null ? R.str(input, "timeSlot") : "06:00",
                "sourceRef", R.str(input, "sourceRef"),
                "requisitionNumber", R.str(input, "requisitionNumber"),
                "deliveryDate", R.str(input, "deliveryDate"),
                "status", "PENDING", "waveId", null, "createdAt", ServiceSupport.now(),
                "packedAt", null, "handedOverAt", null);
        mapper.insertOutboundOrder(order);
        for (Object o : (List<Object>) linesObj) {
            Map<String, Object> l = (Map<String, Object>) o;
            int qty = ServiceSupport.qtyOf(l, "qty", 0);
            mapper.insertOutboundLine(R.of("id", mapper.nextId(), "orderId", id,
                    "skuCode", R.requireText(l, "skuCode", "SKU"), "skuName", R.str(l, "skuName"),
                    "qty", qty, "pickedQty", 0,
                    "pickType", qty >= properties.getOps().getWholeCaseThreshold()
                            ? "WHOLE_CASE" : "SPLIT",
                    "tempZone", R.str(l, "tempZone") != null ? R.str(l, "tempZone") : "AMBIENT"));
        }
        return order;
    }
}
