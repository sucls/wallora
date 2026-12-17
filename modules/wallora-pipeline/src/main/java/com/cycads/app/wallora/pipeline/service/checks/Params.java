package com.cycads.app.wallora.pipeline.service.checks;

import java.util.Map;

/** jsonb 参数（Number 或其子类）的安全读取。 */
public final class Params {

    private Params() {
    }

    public static int toInt(Map<String, Object> params, String key, int fallback) {
        Object value = params.get(key);
        return value instanceof Number n ? n.intValue() : fallback;
    }

    public static long toLong(Map<String, Object> params, String key, long fallback) {
        Object value = params.get(key);
        return value instanceof Number n ? n.longValue() : fallback;
    }

    public static double toDouble(Map<String, Object> params, String key, double fallback) {
        Object value = params.get(key);
        return value instanceof Number n ? n.doubleValue() : fallback;
    }
}
