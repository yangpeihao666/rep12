package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.R;
import com.sky.wms.domain.StateMachine;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 作业任务确认：扫码校验（库位码或 SKU 码）+ 数量确认，按类型落账：
 * PUTAWAY 加批次库存 / PICK 扣批次（FEFO 分配的批次）/ MOVE·REPLENISH 转库位。
 * 缺货登记置 SHORTAGE 并联动出库单。
 */
@Service
public class TaskService {
    private final WmsMapper mapper;
    private final StockOps stockOps;
    private final OutboxService outbox;
    private final InboundService inboundService;
    public TaskService(WmsMapper mapper, StockOps stockOps, OutboxService outbox,
                       InboundService inboundService) {
        this.mapper = mapper; this.stockOps = stockOps; this.outbox = outbox;
        this.inboundService = inboundService;
    }

    public List<Map<String, Object>> listTasks(String type, String status) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : mapper.listTask()) {
            if (type != null && !type.isEmpty() && !type.equals(R.str(t, "type"))) continue;
            if (status != null && !status.isEmpty() && !status.equals(R.str(t, "status"))) continue;
            out.add(t);
        }
        out.sort(Comparator.comparingInt(t -> R.int0(t, "pathSeq")));
        return out;
    }

    public Map<String, Object> confirm(long id, Map<String, Object> input) {
        Map<String, Object> task = ServiceSupport.byId(mapper.listTask(), id, "任务");
        StateMachine.require("TASK", R.str(task, "status"), "DONE", "任务");
        String scan = input == null ? null : R.str(input, "scanCode");
        if (scan != null && !scan.isEmpty()
                && !scan.equals(R.str(task, "fromLocation"))
                && !scan.equals(R.str(task, "toLocation"))
                && !scan.equals(R.str(task, "skuCode"))) {
            throw new BizException("扫码不匹配：期望库位/SKU 与任务不一致，扫到 " + scan);
        }
        int qty = ServiceSupport.qtyOf(input, "qty", R.int0(task, "qty"));
        if (qty <= 0 || qty > R.int0(task, "qty")) {
            throw new BizException("确认数量不合法：" + qty + "（任务量 " + R.int0(task, "qty") + "）");
        }
        String type = R.str(task, "type");
        if ("PUTAWAY".equals(type)) confirmPutaway(task, qty);
        else if ("PICK".equals(type)) confirmPick(task, qty);
        else if ("MOVE".equals(type) || "REPLENISH".equals(type)) confirmMove(task, qty);
        else throw new BizException("不支持确认的任务类型：" + type);
        task.put("doneQty", qty);
        task.put("status", "DONE");
        task.put("scanCode", scan);
        task.put("doneAt", ServiceSupport.now());
        mapper.updateTask(task);
        return task;
    }

    private void confirmPutaway(Map<String, Object> task, int qty) {
        Map<String, Object> line = ServiceSupport.byId(mapper.listInboundLine(),
                R.lng(task, "refId"), "入库明细");
        stockOps.addStock(R.str(task, "skuCode"), R.str(task, "skuName"), R.str(task, "batchNo"),
                R.str(task, "expiryDate"), R.str(task, "toLocation"),
                R.str(line, "tempZone"), R.str(line, "abcClass"), qty);
        line.put("putawayQty", R.int0(line, "putawayQty") + qty);
        mapper.updateInboundLine(line);
        // 入库单全部上架完 -> COMPLETED + 发 PUTAWAY_COMPLETED
        Map<String, Object> order = ServiceSupport.byId(mapper.listInboundOrder(),
                R.lng(line, "orderId"), "入库单");
        boolean allDone = true;
        for (Map<String, Object> l : inboundService.linesOf(R.lng(order, "id"))) {
            if (R.int0(l, "putawayQty") < R.int0(l, "receivedQty")) allDone = false;
        }
        if (allDone) {
            order.put("status", "COMPLETED");
            mapper.updateInboundOrder(order);
            // 明细化：逐行 itemCode/batchNo/quantity/locationCode 供 ERP 逐行
            // 校验记账（防双记：ERP 只记流水不增在库）
            java.util.List<Map<String, Object>> lines = new java.util.ArrayList<>();
            for (Map<String, Object> l : inboundService.linesOf(R.lng(order, "id"))) {
                lines.add(R.of("itemCode", R.str(l, "skuCode"),
                        "skuCode", R.str(l, "skuCode"), "skuName", R.str(l, "skuName"),
                        "batchNo", R.str(l, "batchNo"),
                        "quantity", String.valueOf(R.int0(l, "putawayQty")),
                        "locationCode", R.str(l, "recommendedLocation"),
                        "tempZone", R.str(l, "tempZone"),
                        "expiryDate", R.str(l, "expiryDate")));
            }
            outbox.publish("PUTAWAY_COMPLETED", R.str(order, "code"),
                    R.of("inboundCode", R.str(order, "code"),
                            "putawayNo", R.str(order, "code"),
                            "warehouseCode", R.str(order, "warehouseCode") != null
                                    ? R.str(order, "warehouseCode") : "WH-CENTRAL",
                            "sourceType", R.str(order, "sourceType"),
                            "sourceRef", R.str(order, "sourceRef"),
                            "items", lines, "lines", lines));
        }
    }

    private void confirmPick(Map<String, Object> task, int qty) {
        Map<String, Object> stock = stockOps.findStock(R.str(task, "skuCode"),
                R.str(task, "batchNo"), R.str(task, "fromLocation"));
        if (stock == null) throw new BizException("拣货库位无此批次库存：" + R.str(task, "fromLocation"));
        stockOps.deductStock(stock, qty);
        Map<String, Object> line = ServiceSupport.byId(mapper.listOutboundLine(),
                R.lng(task, "refId"), "出库明细");
        line.put("pickedQty", R.int0(line, "pickedQty") + qty);
        mapper.updateOutboundLine(line);
    }

    private void confirmMove(Map<String, Object> task, int qty) {
        Map<String, Object> stock = stockOps.findStock(R.str(task, "skuCode"),
                R.str(task, "batchNo"), R.str(task, "fromLocation"));
        if (stock == null) throw new BizException("源库位无此批次库存：" + R.str(task, "fromLocation"));
        String expiry = R.str(stock, "expiryDate");
        String tempZone = R.str(stock, "tempZone");
        String abc = R.str(stock, "abcClass");
        stockOps.deductStock(stock, qty);
        stockOps.addStock(R.str(task, "skuCode"), R.str(task, "skuName"), R.str(task, "batchNo"),
                expiry, R.str(task, "toLocation"), tempZone, abc, qty);
    }

    /** 缺货登记：任务置 SHORTAGE，出库单联动 SHORTAGE（波次完成时仍可打包已拣部分）。 */
    public Map<String, Object> shortage(long id, Map<String, Object> input) {
        Map<String, Object> task = ServiceSupport.byId(mapper.listTask(), id, "任务");
        StateMachine.require("TASK", R.str(task, "status"), "SHORTAGE", "任务");
        int qty = ServiceSupport.qtyOf(input, "qty", R.int0(task, "qty"));
        task.put("status", "SHORTAGE");
        task.put("remark", "缺货" + qty + "："
                + (input == null ? "" : String.valueOf(R.str(input, "reason"))));
        mapper.updateTask(task);
        if ("PICK".equals(R.str(task, "type")) && R.lng(task, "refId") != null) {
            Map<String, Object> line = ServiceSupport.byId(mapper.listOutboundLine(),
                    R.lng(task, "refId"), "出库明细");
            Map<String, Object> order = ServiceSupport.byId(mapper.listOutboundOrder(),
                    R.lng(line, "orderId"), "出库单");
            if (StateMachine.can("OUTBOUND", R.str(order, "status"), "SHORTAGE")) {
                order.put("status", "SHORTAGE");
                mapper.updateOutboundOrder(order);
            }
        }
        return task;
    }
}
