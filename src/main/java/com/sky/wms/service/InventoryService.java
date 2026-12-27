package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.R;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * W3 移库/补货/冻结解冻：生成作业任务（operator 扫码确认落账）；
 * 冻结直接调批次 frozenQty 并发 BATCH_FROZEN（FEFO 分配自动跳过冻结量）。
 */
@Service
public class InventoryService {
    private final WmsMapper mapper;
    private final StockOps stockOps;
    private final OutboxService outbox;
    public InventoryService(WmsMapper mapper, StockOps stockOps, OutboxService outbox) {
        this.mapper = mapper; this.stockOps = stockOps; this.outbox = outbox;
    }

    /** 移库任务：源库位批次 -> 目标库位（温区须一致）。 */
    public Map<String, Object> move(Map<String, Object> input) {
        String sku = R.requireText(input, "skuCode", "SKU");
        String from = R.requireText(input, "fromLocation", "源库位");
        String to = R.requireText(input, "toLocation", "目标库位");
        int qty = ServiceSupport.qtyOf(input, "qty", 0);
        if (qty <= 0) throw new BizException("移库数量必须大于 0");
        Map<String, Object> stock = stockOps.findStock(sku, R.str(input, "batchNo"), from);
        if (stock == null) throw new BizException("源库位无此 SKU 库存：" + from);
        Map<String, Object> target = stockOps.locationByCode(to);
        if (!R.str(stock, "tempZone").equals(R.str(target, "zone"))) {
            throw new BizException("目标库位温区不匹配：" + to);
        }
        return createTask("MOVE", stock, from, to, qty, "移库");
    }

    /** 补货任务：从存量库位（同 SKU 可用量最大者）补到拣货面库位。 */
    public Map<String, Object> replenish(Map<String, Object> input) {
        String sku = R.requireText(input, "skuCode", "SKU");
        String to = R.requireText(input, "toLocation", "拣货面库位");
        int qty = ServiceSupport.qtyOf(input, "qty", 0);
        if (qty <= 0) throw new BizException("补货数量必须大于 0");
        Map<String, Object> best = null;
        for (Map<String, Object> s : mapper.listStock()) {
            if (!sku.equals(R.str(s, "skuCode")) || to.equals(R.str(s, "locationCode"))) continue;
            int available = R.int0(s, "qty") - R.int0(s, "frozenQty");
            if (available < qty) continue;
            if (best == null || available > R.int0(best, "qty") - R.int0(best, "frozenQty")) best = s;
        }
        if (best == null) throw new BizException("无足够存量可补货：" + sku);
        return createTask("REPLENISH", best, R.str(best, "locationCode"), to, qty, "补货到拣货面");
    }

    private Map<String, Object> createTask(String type, Map<String, Object> stock,
                                           String from, String to, int qty, String remark) {
        Map<String, Object> task = R.of("id", mapper.nextId(),
                "code", ServiceSupport.code("TASK-" + type), "type", type, "status", "PENDING",
                "skuCode", R.str(stock, "skuCode"), "skuName", R.str(stock, "skuName"),
                "qty", qty, "doneQty", 0, "fromLocation", from, "toLocation", to,
                "batchNo", R.str(stock, "batchNo"), "expiryDate", R.str(stock, "expiryDate"),
                "refType", "MANUAL", "refId", null, "assignee", "operator", "pathSeq", 1,
                "scanCode", null, "createdAt", ServiceSupport.now(), "doneAt", null,
                "remark", remark);
        mapper.insertTask(task);
        return task;
    }

    /** 批次冻结：frozenQty 增加（不超过 qty），发 BATCH_FROZEN。 */
    public Map<String, Object> freeze(Map<String, Object> input) {
        Map<String, Object> stock = locate(input);
        int qty = ServiceSupport.qtyOf(input, "qty", R.int0(stock, "qty") - R.int0(stock, "frozenQty"));
        if (qty <= 0 || R.int0(stock, "frozenQty") + qty > R.int0(stock, "qty")) {
            throw new BizException("冻结数量不合法：" + qty);
        }
        stock.put("frozenQty", R.int0(stock, "frozenQty") + qty);
        mapper.updateStock(stock);
        outbox.publish("BATCH_FROZEN", batchAggregate(stock),
                batchPayload(stock, qty, "frozenQty", R.str(input, "reason")));
        return stock;
    }

    /** 解冻：frozenQty 减少（不低于 0），发 BATCH_UNFROZEN 供 ERP 回可用量。 */
    public Map<String, Object> unfreeze(Map<String, Object> input) {
        Map<String, Object> stock = locate(input);
        int qty = ServiceSupport.qtyOf(input, "qty", R.int0(stock, "frozenQty"));
        if (qty <= 0 || qty > R.int0(stock, "frozenQty")) {
            throw new BizException("解冻数量不合法：" + qty);
        }
        stock.put("frozenQty", R.int0(stock, "frozenQty") - qty);
        mapper.updateStock(stock);
        outbox.publish("BATCH_UNFROZEN", batchAggregate(stock),
                batchPayload(stock, qty, "unfrozenQty", R.str(input, "reason")));
        return stock;
    }

    private static String batchAggregate(Map<String, Object> stock) {
        return R.str(stock, "skuCode") + ":" + R.str(stock, "batchNo");
    }

    /** 冻结/解冻明细 payload：顶层单行字段 + lines 行级明细（ERP 逐行校验）。 */
    private static Map<String, Object> batchPayload(Map<String, Object> stock, int qty,
                                                    String qtyKey, String reason) {
        Map<String, Object> line = R.of("itemCode", R.str(stock, "skuCode"),
                "skuCode", R.str(stock, "skuCode"), "skuName", R.str(stock, "skuName"),
                "batchNo", R.str(stock, "batchNo"),
                "quantity", String.valueOf(qty), qtyKey, qty,
                "locationCode", R.str(stock, "locationCode"),
                "tempZone", R.str(stock, "tempZone"), "reason", reason);
        return R.of("warehouseCode", "WH-CENTRAL",
                "itemCode", R.str(stock, "skuCode"), "skuCode", R.str(stock, "skuCode"),
                "batchNo", R.str(stock, "batchNo"), "locationCode", R.str(stock, "locationCode"),
                "quantity", String.valueOf(qty), qtyKey, qty, "reason", reason,
                "items", java.util.Collections.singletonList(line),
                "lines", java.util.Collections.singletonList(line));
    }

    private Map<String, Object> locate(Map<String, Object> input) {
        String sku = R.requireText(input, "skuCode", "SKU");
        String location = R.str(input, "locationCode");
        for (Map<String, Object> s : mapper.listStock()) {
            if (!sku.equals(R.str(s, "skuCode"))) continue;
            if (R.str(input, "batchNo") != null
                    && !R.str(input, "batchNo").equals(R.str(s, "batchNo"))) continue;
            if (location != null && !location.equals(R.str(s, "locationCode"))) continue;
            return s;
        }
        throw new BizException("批次库存不存在：" + sku);
    }
}
