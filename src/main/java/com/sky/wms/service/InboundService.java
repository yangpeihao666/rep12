package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.R;
import com.sky.wms.domain.PutawayStrategy;
import com.sky.wms.domain.StateMachine;
import com.sky.wms.domain.TempZone;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * W1 入库：收货登记（对 ERP 采购/MES 完工指令）、质检抽检预留、批次保质期、
 * 上架任务策略推荐、cross-dock 越库直转集货。扫码上架确认在 TaskService。
 */
@Service
public class InboundService {
    private final WmsMapper mapper;
    private final OutboxService outbox;
    public InboundService(WmsMapper mapper, OutboxService outbox) {
        this.mapper = mapper; this.outbox = outbox;
    }

    public List<Map<String, Object>> listOrders() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> o : mapper.listInboundOrder()) out.add(withLines(o));
        return out;
    }

    public Map<String, Object> withLines(Map<String, Object> order) {
        Map<String, Object> view = new LinkedHashMap<>(order);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Map<String, Object> l : mapper.listInboundLine()) {
            if (Objects.equals(R.lng(l, "orderId"), R.lng(order, "id"))) lines.add(l);
        }
        view.put("lines", lines);
        return view;
    }

    /** 建入库单（手工或集成指令共用）：lines 必填，温区校验。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> createOrder(Map<String, Object> input) {
        Object linesObj = input.get("lines");
        if (!(linesObj instanceof List) || ((List<?>) linesObj).isEmpty()) {
            throw new BizException("入库明细 lines 不能为空");
        }
        long id = mapper.nextId();
        Map<String, Object> order = R.of("id", id,
                "code", R.str(input, "code") != null ? R.str(input, "code") : ServiceSupport.code("IN"),
                "sourceType", R.str(input, "sourceType") != null ? R.str(input, "sourceType") : "MANUAL",
                "sourceRef", R.str(input, "sourceRef"),
                "supplier", R.str(input, "supplier"),
                "supplierCode", R.str(input, "supplierCode"),
                "poNumber", R.str(input, "poNumber"),
                "expectedArrivalDate", R.str(input, "expectedArrivalDate"),
                "warehouseCode", R.str(input, "warehouseCode"),
                // ASN 预告单 status=PREORDER（收货预约），其余待收货 PENDING
                "status", R.str(input, "status") != null ? R.str(input, "status") : "PENDING",
                "crossDock", R.bool(input, "crossDock") ? 1 : 0,
                "createdAt", ServiceSupport.now(), "receivedAt", null);
        mapper.insertInboundOrder(order);
        for (Object o : (List<Object>) linesObj) {
            Map<String, Object> l = (Map<String, Object>) o;
            String zone = R.str(l, "tempZone") == null ? TempZone.AMBIENT : R.str(l, "tempZone");
            if (!TempZone.isValid(zone)) throw new BizException("温区不合法：" + zone);
            mapper.insertInboundLine(R.of("id", mapper.nextId(), "orderId", id,
                    "skuCode", R.requireText(l, "skuCode", "SKU"),
                    "skuName", R.str(l, "skuName"),
                    "qty", ServiceSupport.qtyOf(l, "qty", 0),
                    "receivedQty", 0,
                    "batchNo", R.str(l, "batchNo") != null ? R.str(l, "batchNo")
                            : "B" + java.time.LocalDate.now(),
                    "expiryDate", R.str(l, "expiryDate"),
                    "tempZone", zone, "qcStatus", "PENDING",
                    "recommendedLocation", null, "putawayQty", 0,
                    "abcClass", R.str(l, "abcClass") != null ? R.str(l, "abcClass") : "B"));
        }
        return withLines(order);
    }

    /**
     * 收货登记：实收量默认=应收量（可传 lines 覆盖），质检抽检预留——
     * 大批量（>=100）标记 SAMPLE 抽检、其余 PASS；生成上架推荐库位。
     * cross-dock 单收货即直转集货交接（不上架），发 COLLECTION_COMPLETED。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> receive(long id, Map<String, Object> input) {
        Map<String, Object> order = ServiceSupport.byId(mapper.listInboundOrder(), id, "入库单");
        StateMachine.require("INBOUND", R.str(order, "status"), "RECEIVED", "入库单");
        Map<Long, Integer> receivedOverride = new HashMap<>();
        if (input != null && input.get("lines") instanceof List) {
            for (Object o : (List<Object>) input.get("lines")) {
                Map<String, Object> l = (Map<String, Object>) o;
                if (R.lng(l, "id") != null) {
                    receivedOverride.put(R.lng(l, "id"), ServiceSupport.qtyOf(l, "receivedQty", 0));
                }
            }
        }
        for (Map<String, Object> line : linesOf(id)) {
            int received = receivedOverride.getOrDefault(R.lng(line, "id"), R.int0(line, "qty"));
            line.put("receivedQty", received);
            line.put("qcStatus", received >= 100 ? "SAMPLE" : "PASS"); // 抽检预留口径
            String recommended = PutawayStrategy.bestCode(mapper.listLocation(), mapper.listStock(),
                    R.str(line, "skuCode"), R.str(line, "tempZone"), Math.max(1, received),
                    R.str(line, "abcClass"));
            line.put("recommendedLocation", recommended);
            mapper.updateInboundLine(line);
        }
        order.put("receivedAt", ServiceSupport.now());
        if (R.int0(order, "crossDock") == 1) {
            order.put("status", "CROSS_DOCK");
            mapper.updateInboundOrder(order);
            // 集货完成供 TMS 建单：顶层 storeCode/配送单关联键（sourceRef），
            // 越库单门店未知时 storeCode 可空，TMS 以 sourceRef 对单
            java.util.List<Map<String, Object>> collectionLines = new java.util.ArrayList<>();
            int totalQty = 0;
            java.util.Set<String> zones = new java.util.LinkedHashSet<>();
            for (Map<String, Object> line : linesOf(id)) {
                totalQty += R.int0(line, "receivedQty");
                zones.add(R.str(line, "tempZone"));
                collectionLines.add(R.of("itemCode", R.str(line, "skuCode"),
                        "skuCode", R.str(line, "skuCode"), "skuName", R.str(line, "skuName"),
                        "batchNo", R.str(line, "batchNo"),
                        "quantity", String.valueOf(R.int0(line, "receivedQty")),
                        "tempZone", R.str(line, "tempZone")));
            }
            outbox.publish("COLLECTION_COMPLETED", R.str(order, "sourceRef"),
                    R.of("inboundCode", R.str(order, "code"),
                            "collectionCode", R.str(order, "code"),
                            "crossDock", true, "sourceRef", R.str(order, "sourceRef"),
                            "storeCode", R.str(order, "storeCode"),
                            "deliveryDate", java.time.LocalDate.now().toString(),
                            "totalQty", String.valueOf(totalQty),
                            "zones", new java.util.ArrayList<>(zones),
                            "lines", collectionLines));
        } else {
            order.put("status", "RECEIVED");
            mapper.updateInboundOrder(order);
        }
        return withLines(order);
    }

    /** 生成上架任务（每行一任务，目标=推荐库位，可传 locationCode 覆盖单行）。 */
    public Map<String, Object> putaway(long id, Map<String, Object> input) {
        Map<String, Object> order = ServiceSupport.byId(mapper.listInboundOrder(), id, "入库单");
        StateMachine.require("INBOUND", R.str(order, "status"), "PUTAWAYING", "入库单");
        List<Map<String, Object>> tasks = new ArrayList<>();
        int seq = 1;
        for (Map<String, Object> line : linesOf(id)) {
            int pending = R.int0(line, "receivedQty") - R.int0(line, "putawayQty");
            if (pending <= 0) continue;
            String target = input != null && R.str(input, "locationCode") != null
                    ? R.str(input, "locationCode") : R.str(line, "recommendedLocation");
            if (target == null) {
                target = PutawayStrategy.bestCode(mapper.listLocation(), mapper.listStock(),
                        R.str(line, "skuCode"), R.str(line, "tempZone"), pending,
                        R.str(line, "abcClass"));
            }
            if (target == null) {
                throw new BizException("无可用上架库位（温区/容量/锁定）：" + R.str(line, "skuCode"));
            }
            Map<String, Object> task = R.of("id", mapper.nextId(),
                    "code", ServiceSupport.code("TASK-PUT"), "type", "PUTAWAY", "status", "PENDING",
                    "skuCode", R.str(line, "skuCode"), "skuName", R.str(line, "skuName"),
                    "qty", pending, "doneQty", 0, "fromLocation", "RECEIVING",
                    "toLocation", target, "batchNo", R.str(line, "batchNo"),
                    "expiryDate", R.str(line, "expiryDate"), "refType", "INBOUND_LINE",
                    "refId", R.lng(line, "id"), "assignee", CurrentUser.get().getUsername(),
                    "pathSeq", seq++, "scanCode", null, "createdAt", ServiceSupport.now(),
                    "doneAt", null, "remark", "上架推荐：" + target);
            mapper.insertTask(task);
            tasks.add(task);
        }
        if (tasks.isEmpty()) throw new BizException("无待上架明细");
        order.put("status", "PUTAWAYING");
        mapper.updateInboundOrder(order);
        Map<String, Object> view = withLines(order);
        view.put("tasks", tasks);
        return view;
    }

    public List<Map<String, Object>> linesOf(long orderId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> l : mapper.listInboundLine()) {
            if (Objects.equals(R.lng(l, "orderId"), orderId)) out.add(l);
        }
        return out;
    }
}
