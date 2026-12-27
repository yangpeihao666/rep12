package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.R;
import com.sky.wms.domain.StateMachine;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * W3 盘点：全盘 FULL / 循环 CYCLE（按温区）/ 盲盘 BLIND（响应隐藏账面量）。
 * 录入实盘 -> 差异计算 -> 全部录完待审批 -> 管理员审批调账并发 STOCKTAKE_DIFF。
 */
@Service
public class StocktakeService {
    private final WmsMapper mapper;
    private final OutboxService outbox;
    public StocktakeService(WmsMapper mapper, OutboxService outbox) {
        this.mapper = mapper; this.outbox = outbox;
    }

    public List<Map<String, Object>> listStocktakes() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : mapper.listStocktake()) out.add(withLines(s));
        return out;
    }

    public Map<String, Object> withLines(Map<String, Object> stocktake) {
        boolean blind = "BLIND".equals(R.str(stocktake, "type"))
                && !"APPROVED".equals(R.str(stocktake, "status"));
        Map<String, Object> view = new LinkedHashMap<>(stocktake);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Map<String, Object> l : mapper.listStocktakeLine()) {
            if (!Objects.equals(R.lng(l, "stocktakeId"), R.lng(stocktake, "id"))) continue;
            Map<String, Object> line = new LinkedHashMap<>(l);
            if (blind) { line.put("bookQty", null); line.put("diffQty", null); } // 盲盘防照账抄
            lines.add(line);
        }
        view.put("lines", lines);
        return view;
    }

    public Map<String, Object> create(Map<String, Object> input) {
        String type = input != null && R.str(input, "type") != null ? R.str(input, "type") : "CYCLE";
        String scopeZone = input == null ? null : R.str(input, "scopeZone");
        if (!"FULL".equals(type) && !"CYCLE".equals(type) && !"BLIND".equals(type)) {
            throw new BizException("盘点类型不合法：" + type);
        }
        long id = mapper.nextId();
        Map<String, Object> stocktake = R.of("id", id, "code", ServiceSupport.code("ST"),
                "type", type, "status", "COUNTING", "scopeZone", scopeZone,
                "createdAt", ServiceSupport.now(), "approvedBy", null, "approvedAt", null);
        mapper.insertStocktake(stocktake);
        int count = 0;
        for (Map<String, Object> s : mapper.listStock()) {
            if (R.int0(s, "qty") <= 0) continue;
            if (scopeZone != null && !scopeZone.equals(R.str(s, "zone"))) continue;
            mapper.insertStocktakeLine(R.of("id", mapper.nextId(), "stocktakeId", id,
                    "locationCode", R.str(s, "locationCode"), "skuCode", R.str(s, "skuCode"),
                    "batchNo", R.str(s, "batchNo"), "bookQty", R.int0(s, "qty"),
                    "countedQty", null, "diffQty", null, "status", "PENDING"));
            count++;
        }
        if (count == 0) throw new BizException("盘点范围内无库存批次");
        return withLines(stocktake);
    }

    /** 录入实盘（按库位编码定位行）：算差异，全部录完转待审批。 */
    public Map<String, Object> count(long id, Map<String, Object> input) {
        Map<String, Object> stocktake = ServiceSupport.byId(mapper.listStocktake(), id, "盘点单");
        if (!"COUNTING".equals(R.str(stocktake, "status"))
                && !"CREATED".equals(R.str(stocktake, "status"))) {
            throw new BizException("盘点单状态不允许录入：" + R.str(stocktake, "status"));
        }
        String locationCode = R.requireText(input, "locationCode", "库位编码");
        int counted = ServiceSupport.qtyOf(input, "countedQty", -1);
        if (counted < 0) throw new BizException("实盘数量 countedQty 不能为空");
        Map<String, Object> target = null;
        for (Map<String, Object> l : linesOf(id)) {
            if (locationCode.equals(R.str(l, "locationCode"))
                    && (R.str(input, "skuCode") == null
                        || R.str(input, "skuCode").equals(R.str(l, "skuCode")))) {
                target = l; break;
            }
        }
        if (target == null) throw new BizException("盘点单无此库位行：" + locationCode);
        target.put("countedQty", counted);
        target.put("diffQty", counted - R.int0(target, "bookQty"));
        target.put("status", "COUNTED");
        mapper.updateStocktakeLine(target);
        boolean allCounted = true;
        for (Map<String, Object> l : linesOf(id)) {
            if (!"COUNTED".equals(R.str(l, "status"))) allCounted = false;
        }
        if (allCounted) {
            StateMachine.require("STOCKTAKE", R.str(stocktake, "status"), "PENDING_APPROVAL", "盘点单");
            stocktake.put("status", "PENDING_APPROVAL");
            mapper.updateStocktake(stocktake);
        }
        return withLines(stocktake);
    }

    /** 差异审批：按差异调批次库存（作业域内部账），有差异发 STOCKTAKE_DIFF 给 ERP 对账。 */
    public Map<String, Object> approve(long id) {
        Map<String, Object> stocktake = ServiceSupport.byId(mapper.listStocktake(), id, "盘点单");
        StateMachine.require("STOCKTAKE", R.str(stocktake, "status"), "APPROVED", "盘点单");
        List<Map<String, Object>> diffs = new ArrayList<>();
        for (Map<String, Object> l : linesOf(id)) {
            int diff = R.int0(l, "diffQty");
            if (diff == 0) continue;
            for (Map<String, Object> s : mapper.listStock()) {
                if (R.str(l, "locationCode").equals(R.str(s, "locationCode"))
                        && R.str(l, "skuCode").equals(R.str(s, "skuCode"))) {
                    s.put("qty", Math.max(0, R.int0(s, "qty") + diff));
                    mapper.updateStock(s);
                    break;
                }
            }
            diffs.add(R.of("locationCode", R.str(l, "locationCode"),
                    "itemCode", R.str(l, "skuCode"), "skuCode", R.str(l, "skuCode"),
                    "batchNo", R.str(l, "batchNo"),
                    "bookQty", R.int0(l, "bookQty"),
                    "countedQty", R.int0(l, "countedQty"), "diffQty", diff));
        }
        stocktake.put("status", "APPROVED");
        stocktake.put("approvedBy", CurrentUser.get().getUsername());
        stocktake.put("approvedAt", ServiceSupport.now());
        mapper.updateStocktake(stocktake);
        if (!diffs.isEmpty()) {
            outbox.publish("STOCKTAKE_DIFF", R.str(stocktake, "code"),
                    R.of("stocktakeCode", R.str(stocktake, "code"),
                            "stocktakeNo", R.str(stocktake, "code"),
                            "warehouseCode", "WH-CENTRAL",
                            "approvalStatus", "APPROVED",
                            "type", R.str(stocktake, "type"),
                            "diffs", diffs, "items", diffs, "lines", diffs));
        }
        return withLines(stocktake);
    }

    public List<Map<String, Object>> linesOf(long stocktakeId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> l : mapper.listStocktakeLine()) {
            if (Objects.equals(R.lng(l, "stocktakeId"), stocktakeId)) out.add(l);
        }
        return out;
    }
}
