package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.R;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 批次库存与库位占用联动（作业域内部账，不算成本——成本归 ERP）：
 * 入库加批次、出库扣批次、移库转批次时同步库位 usedQty/status，保持热力图与实物一致。
 */
@Component
public class StockOps {
    private final WmsMapper mapper;
    public StockOps(WmsMapper mapper) { this.mapper = mapper; }

    public Map<String, Object> locationByCode(String code) {
        return ServiceSupport.byCode(mapper.listLocation(), code, "库位");
    }

    /** 找同 SKU+批次+库位库存行，无则 null。 */
    public Map<String, Object> findStock(String skuCode, String batchNo, String locationCode) {
        for (Map<String, Object> s : mapper.listStock()) {
            if (skuCode.equals(R.str(s, "skuCode"))
                    && locationCode.equals(R.str(s, "locationCode"))
                    && (batchNo == null || batchNo.equals(R.str(s, "batchNo")))) {
                return s;
            }
        }
        return null;
    }

    /** 上架入库：同批次合并，否则新建批次行；库位占用同步。 */
    public void addStock(String skuCode, String skuName, String batchNo, String expiryDate,
                         String locationCode, String tempZone, String abcClass, int qty) {
        Map<String, Object> loc = locationByCode(locationCode);
        if ("LOCKED".equals(R.str(loc, "status")) || "FROZEN".equals(R.str(loc, "status"))) {
            throw new BizException("库位已锁定/冻结，不可上架：" + locationCode);
        }
        if (R.int0(loc, "usedQty") + qty > R.int0(loc, "capacityQty")) {
            throw new BizException("库位容量不足：" + locationCode);
        }
        Map<String, Object> stock = findStock(skuCode, batchNo, locationCode);
        if (stock == null) {
            mapper.insertStock(R.of("id", mapper.nextId(), "skuCode", skuCode, "skuName", skuName,
                    "batchNo", batchNo, "expiryDate", expiryDate, "locationCode", locationCode,
                    "zone", R.str(loc, "zone"), "qty", qty, "frozenQty", 0,
                    "abcClass", abcClass == null ? "B" : abcClass, "tempZone", tempZone));
        } else {
            stock.put("qty", R.int0(stock, "qty") + qty);
            mapper.updateStock(stock);
        }
        loc.put("usedQty", R.int0(loc, "usedQty") + qty);
        loc.put("status", "OCCUPIED");
        mapper.updateLocation(loc);
    }

    /** 拣货/移出扣减：可用量（qty-frozenQty）不足抛错，FEFO 强制在分配层已排序。 */
    public void deductStock(Map<String, Object> stock, int qty) {
        int available = R.int0(stock, "qty") - R.int0(stock, "frozenQty");
        if (qty > available) {
            throw new BizException("批次可用库存不足：" + R.str(stock, "skuCode")
                    + " " + R.str(stock, "batchNo") + " 可用" + available);
        }
        stock.put("qty", R.int0(stock, "qty") - qty);
        mapper.updateStock(stock);
        Map<String, Object> loc = locationByCode(R.str(stock, "locationCode"));
        int used = Math.max(0, R.int0(loc, "usedQty") - qty);
        loc.put("usedQty", used);
        if (used == 0 && "OCCUPIED".equals(R.str(loc, "status"))) loc.put("status", "EMPTY");
        mapper.updateLocation(loc);
    }

    public List<Map<String, Object>> stocks() { return mapper.listStock(); }
    public List<Map<String, Object>> locations() { return mapper.listLocation(); }
}
