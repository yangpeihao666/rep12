package com.sky.wms.domain;

import com.sky.wms.common.R;

import java.time.LocalDate;
import java.util.*;

/**
 * FEFO 分配（纯逻辑可单测）：先到期先出，强制按保质期升序扣批次；
 * 过期批次、冻结量（qty-frozenQty 为可用）不可分配；不足返回 shortage 差额由调用方记缺货。
 */
public final class FefoAllocator {
    private FefoAllocator() {}

    public static class Allocation {
        public final Map<String, Object> stock;
        public final int qty;
        Allocation(Map<String, Object> s, int q) { stock = s; qty = q; }
    }
    public static class Result {
        public final List<Allocation> allocations = new ArrayList<>();
        public int shortage = 0;
    }

    public static Result allocate(List<Map<String, Object>> stocks, String skuCode,
                                  int needQty, LocalDate today) {
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (Map<String, Object> s : stocks) {
            if (!skuCode.equals(R.str(s, "skuCode"))) continue;
            int available = R.int0(s, "qty") - R.int0(s, "frozenQty");
            if (available <= 0) continue;
            String expiry = R.str(s, "expiryDate");
            if (expiry != null && LocalDate.parse(expiry).isBefore(today)) continue; // 过期禁用
            candidates.add(s);
        }
        candidates.sort(Comparator.comparing(s -> {
            String e = R.str(s, "expiryDate");
            return e == null ? "9999-12-31" : e;
        }));
        Result result = new Result();
        int remaining = needQty;
        for (Map<String, Object> s : candidates) {
            if (remaining <= 0) break;
            int available = R.int0(s, "qty") - R.int0(s, "frozenQty");
            int take = Math.min(available, remaining);
            result.allocations.add(new Allocation(s, take));
            remaining -= take;
        }
        result.shortage = remaining;
        return result;
    }

    /** 效期预警：days 天内到期（含已过期）的批次，按到期升序。 */
    public static List<Map<String, Object>> expiringWithin(List<Map<String, Object>> stocks,
                                                           int days, LocalDate today) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : stocks) {
            if (R.int0(s, "qty") <= 0) continue;
            String expiry = R.str(s, "expiryDate");
            if (expiry == null) continue;
            if (!LocalDate.parse(expiry).isAfter(today.plusDays(days))) out.add(s);
        }
        out.sort(Comparator.comparing(s -> R.str(s, "expiryDate")));
        return out;
    }
}
