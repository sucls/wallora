package com.cycads.app.wallora.ingest.adapter.api.json;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.cycads.app.wallora.ingest.adapter.api.http.ApiHttpException;

/**
 * API 适配器内部用到的极薄 JSON 工具，避免每个适配器各写一套空值处理。
 *
 * <p>位于 {@code adapter.api.json} 子包，被声明式适配器与 builtin 适配器跨包调用，
 * 因此对外暴露；仅限 ingest 模块内部使用，不作为模块 SPI。
 */
public final class Json {

    static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() {
    }

    public static JsonNode parse(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (Exception e) {
            throw new ApiHttpException("响应不是合法 JSON", e);
        }
    }

    public static String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        String s = v.asText();
        return s.isBlank() ? null : s.trim();
    }

    public static String write(ObjectNode node) {
        return node.toString();
    }

    /** 序列化任意对象为 JSON 文本；由调用方决定序列化失败的降级方式。 */
    public static String writeValueAsString(Object value) throws JsonProcessingException {
        return MAPPER.writeValueAsString(value);
    }
}
