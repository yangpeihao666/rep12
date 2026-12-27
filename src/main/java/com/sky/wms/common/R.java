package com.sky.wms.common;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Map 行取值小工具：Mapper 返回 Map<String,Object>（Oracle NUMBER->BigDecimal），
 * 服务层统一经此取数，避免各处 instanceof/强转散落。视图 Map 直接序列化给前端。
 * 内存仓储（demo）存 Long/Integer/BigDecimal/String，同一套取数逻辑兼容两种来源。
 */
public final class R {
    private R() {}
    public static String str(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        return v == null ? null : String.valueOf(v);
    }
    public static BigDecimal bd(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v == null) return null;
        if (v instanceof BigDecimal) return (BigDecimal) v;
        return new BigDecimal(String.valueOf(v));
    }
    public static BigDecimal bd0(Map<String, Object> m, String k) {
        BigDecimal v = bd(m, k); return v == null ? BigDecimal.ZERO : v;
    }
    public static Long lng(Map<String, Object> m, String k) {
        BigDecimal v = bd(m, k); return v == null ? null : v.longValue();
    }
    public static int int0(Map<String, Object> m, String k) {
        BigDecimal v = bd(m, k); return v == null ? 0 : v.intValue();
    }
    public static boolean bool(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v instanceof Boolean) return (Boolean) v;
        BigDecimal n = bd(m, k); return n != null && n.intValue() != 0;
    }
    /** 合并：以已存行为底、输入覆盖（update 全字段语句防把未传字段刷成 null）。 */
    public static Map<String, Object> merge(Map<String, Object> base, Map<String, Object> input) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (base != null) out.putAll(base);
        if (input != null) out.putAll(input);
        return out;
    }
    public static Map<String, Object> of(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put(String.valueOf(kv[i]), kv[i + 1]);
        return out;
    }
    public static void require(boolean cond, String msg) {
        if (!cond) throw new BizException(msg);
    }
    public static String requireText(Map<String, Object> m, String k, String label) {
        String v = str(m, k);
        if (v == null || v.trim().isEmpty()) throw new BizException(label + "不能为空");
        return v.trim();
    }
    /** 输入里的 id 字段（JSON number/string 均可）转 Long，缺失返回 null。 */
    public static Long idOf(Map<String, Object> m, String k) {
        return lng(m, k);
    }
    /** 温区等入参兼容数组与逗号字符串，统一落库为逗号字符串。 */
    @SuppressWarnings("unchecked")
    public static String csvOf(Object v) {
        if (v == null) return null;
        if (v instanceof List) {
            StringBuilder sb = new StringBuilder();
            for (Object o : (List<Object>) v) {
                if (o == null) continue;
                String s = String.valueOf(o).trim();
                if (s.isEmpty()) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(s);
            }
            return sb.toString();
        }
        return String.valueOf(v).trim();
    }
}
