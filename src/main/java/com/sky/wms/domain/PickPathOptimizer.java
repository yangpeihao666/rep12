package com.sky.wms.domain;

import com.sky.wms.common.R;

import java.util.*;

/**
 * 拣货路径优化（纯逻辑可单测）：S 型（巷道蛇形：奇巷道正序、偶巷道逆序）与
 * 最近邻两种走法都算总距离，取短者。坐标取库位 posX/posY，起点月台 (0,0)。
 */
public final class PickPathOptimizer {
    private PickPathOptimizer() {}

    public static class Result {
        public final List<Map<String, Object>> ordered;
        public final String method;
        public final double distance;
        Result(List<Map<String, Object>> o, String m, double d) { ordered = o; method = m; distance = d; }
    }

    public static Result optimize(List<Map<String, Object>> points) {
        if (points == null || points.isEmpty()) return new Result(new ArrayList<>(), "S_SHAPE", 0);
        List<Map<String, Object>> s = sShape(points);
        List<Map<String, Object>> n = nearestNeighbor(points);
        double ds = distance(s), dn = distance(n);
        return ds <= dn ? new Result(s, "S_SHAPE", ds) : new Result(n, "NEAREST", dn);
    }

    /** S 型：按巷道升序，巷道内按货架位蛇形（奇数巷道升序、偶数巷道降序），不回头。 */
    public static List<Map<String, Object>> sShape(List<Map<String, Object>> points) {
        List<Map<String, Object>> out = new ArrayList<>(points);
        out.sort((a, b) -> {
            int aisleA = R.int0(a, "aisle"), aisleB = R.int0(b, "aisle");
            if (aisleA != aisleB) return Integer.compare(aisleA, aisleB);
            int cmp = Integer.compare(R.int0(a, "rack"), R.int0(b, "rack"));
            if (cmp == 0) cmp = Integer.compare(R.int0(a, "levelNo"), R.int0(b, "levelNo"));
            return aisleA % 2 == 1 ? cmp : -cmp;
        });
        return out;
    }

    /** 最近邻：每步选离当前位置最近的未访点（贪心，点少时常优于 S 型）。 */
    public static List<Map<String, Object>> nearestNeighbor(List<Map<String, Object>> points) {
        List<Map<String, Object>> rest = new ArrayList<>(points);
        List<Map<String, Object>> out = new ArrayList<>();
        double cx = 0, cy = 0;
        while (!rest.isEmpty()) {
            Map<String, Object> best = null;
            double bestDist = Double.MAX_VALUE;
            for (Map<String, Object> p : rest) {
                double d = Math.hypot(R.int0(p, "posX") - cx, R.int0(p, "posY") - cy);
                if (d < bestDist) { bestDist = d; best = p; }
            }
            out.add(best);
            rest.remove(best);
            cx = R.int0(best, "posX"); cy = R.int0(best, "posY");
        }
        return out;
    }

    public static double distance(List<Map<String, Object>> ordered) {
        double total = 0, cx = 0, cy = 0;
        for (Map<String, Object> p : ordered) {
            total += Math.hypot(R.int0(p, "posX") - cx, R.int0(p, "posY") - cy);
            cx = R.int0(p, "posX"); cy = R.int0(p, "posY");
        }
        return total;
    }
}
