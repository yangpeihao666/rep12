package com.sky.wms.domain;

import com.sky.wms.common.R;

import java.util.*;

/**
 * 上架策略推荐（纯逻辑可单测）：温区硬匹配 + 容量承重校验后打分排序。
 * 打分：同品集中（已有同 SKU 库位优先，减拣货分散）> ABC/周转分区
 * （A 类进 FAST 快流区近出入口、C 类进 SLOW）> 就近（距月台原点距离）> 空位优先。
 * 锁定/冻结库位不可上架。
 */
public final class PutawayStrategy {
    private PutawayStrategy() {}

    public static class Candidate {
        public final Map<String, Object> location;
        public final double score;
        public final String reason;
        Candidate(Map<String, Object> l, double s, String r) { location = l; score = s; reason = r; }
    }

    public static List<Candidate> recommend(List<Map<String, Object>> locations,
                                            List<Map<String, Object>> stocks,
                                            String skuCode, String tempZone,
                                            int qty, String abcClass) {
        // 已有同品库位集合（同品集中）
        Set<String> sameSkuLocations = new HashSet<>();
        for (Map<String, Object> s : stocks) {
            if (skuCode != null && skuCode.equals(R.str(s, "skuCode")) && R.int0(s, "qty") > 0) {
                sameSkuLocations.add(R.str(s, "locationCode"));
            }
        }
        List<Candidate> out = new ArrayList<>();
        for (Map<String, Object> loc : locations) {
            if (!tempZone.equals(R.str(loc, "zone"))) continue; // 温区硬匹配
            String status = R.str(loc, "status");
            if ("LOCKED".equals(status) || "FROZEN".equals(status)) continue;
            int free = R.int0(loc, "capacityQty") - R.int0(loc, "usedQty");
            if (free < qty) continue; // 容量不足
            double score = 0;
            List<String> reasons = new ArrayList<>();
            if (sameSkuLocations.contains(R.str(loc, "code"))) {
                score += 100; reasons.add("同品集中");
            }
            String turnover = R.str(loc, "turnoverZone");
            if (("A".equals(abcClass) && "FAST".equals(turnover))
                    || ("C".equals(abcClass) && "SLOW".equals(turnover))
                    || ("B".equals(abcClass))) {
                score += 30; reasons.add("ABC周转分区匹配");
            }
            double dist = Math.hypot(R.int0(loc, "posX"), R.int0(loc, "posY"));
            score += Math.max(0, 50 - dist); // 就近：距月台越近分越高
            if ("EMPTY".equals(status)) { score += 10; reasons.add("空位"); }
            if (reasons.isEmpty()) reasons.add("就近可用");
            out.add(new Candidate(loc, score, String.join("+", reasons)));
        }
        out.sort((a, b) -> Double.compare(b.score, a.score));
        return out;
    }

    /** 推荐首选库位编码，无可用返回 null（调用方报错提示扩容/解锁）。 */
    public static String bestCode(List<Map<String, Object>> locations,
                                  List<Map<String, Object>> stocks,
                                  String skuCode, String tempZone, int qty, String abcClass) {
        List<Candidate> c = recommend(locations, stocks, skuCode, tempZone, qty, abcClass);
        return c.isEmpty() ? null : R.str(c.get(0).location, "code");
    }
}
