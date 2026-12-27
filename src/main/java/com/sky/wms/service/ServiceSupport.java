package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.R;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 服务层共用小工具：时间戳、编码生成、按 id/编码查行（查不到抛业务异常）。 */
public final class ServiceSupport {
    private ServiceSupport() {}
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static String now() { return LocalDateTime.now().format(TS); }
    public static String code(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
    public static Map<String, Object> byId(List<Map<String, Object>> rows, long id, String label) {
        for (Map<String, Object> r : rows) {
            if (R.lng(r, "id") != null && R.lng(r, "id") == id) return r;
        }
        throw new BizException(label + "不存在：" + id);
    }
    public static Map<String, Object> byCode(List<Map<String, Object>> rows, String code, String label) {
        for (Map<String, Object> r : rows) {
            if (code != null && code.equals(R.str(r, "code"))) return r;
        }
        throw new BizException(label + "不存在：" + code);
    }
    public static int qtyOf(Map<String, Object> input, String key, int def) {
        Integer v = input == null ? null : (R.bd(input, key) == null ? null : R.bd(input, key).intValue());
        return v == null ? def : v;
    }
}
