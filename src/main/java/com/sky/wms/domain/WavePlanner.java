package com.sky.wms.domain;

import com.sky.wms.common.R;

import java.util.*;

/**
 * 波次组单（纯逻辑可单测）：待组波出库单按 线路 routeCode + 时段 timeSlot 分组，
 * 同组内按门店排序，单波订单数超上限拆波（防一波拣不完误发车）。
 */
public final class WavePlanner {
    private WavePlanner() {}

    public static List<List<Map<String, Object>>> group(List<Map<String, Object>> pendingOrders,
                                                        int maxOrdersPerWave) {
        Map<String, List<Map<String, Object>>> byKey = new TreeMap<>();
        for (Map<String, Object> o : pendingOrders) {
            String key = R.str(o, "routeCode") + "|" + R.str(o, "timeSlot");
            byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(o);
        }
        List<List<Map<String, Object>>> waves = new ArrayList<>();
        int cap = maxOrdersPerWave <= 0 ? 10 : maxOrdersPerWave;
        for (List<Map<String, Object>> group : byKey.values()) {
            group.sort(Comparator.comparing(o -> String.valueOf(R.str(o, "storeCode"))));
            for (int i = 0; i < group.size(); i += cap) {
                waves.add(new ArrayList<>(group.subList(i, Math.min(group.size(), i + cap))));
            }
        }
        return waves;
    }
}
