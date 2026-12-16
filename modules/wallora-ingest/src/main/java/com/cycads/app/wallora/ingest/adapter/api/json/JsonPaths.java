package com.cycads.app.wallora.ingest.adapter.api.json;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import com.cycads.app.wallora.ingest.adapter.api.http.ApiHttpException;

/**
 * 声明式 API 适配器的 JSON 取值工具：点路径 + 数组下标。
 *
 * <p>路径示例：{@code data}、{@code images.print.url}、{@code creators[0].description}、
 * {@code items[0].assets[1].url}。路径不存在或值为 null 时返回 null，不抛异常——
 * 字段是否必需由调用方（候选必填 ID / 图片地址）判断。
 */
public final class JsonPaths {

    private JsonPaths() {
    }

    /** 解析 JSON 文本；非法 JSON 抛 {@link ApiHttpException}。 */
    public static JsonNode parse(String json) {
        return Json.parse(json);
    }

    /** 按路径取值；不存在返回 null。空路径返回 null。 */
    public static JsonNode at(JsonNode root, String path) {
        if (root == null || path == null || path.isBlank()) {
            return null;
        }
        JsonNode cur = root;
        for (String segment : path.split("\\.", -1)) {
            cur = step(cur, segment);
            if (cur == null) {
                return null;
            }
        }
        return cur;
    }

    /** 取标量文本并 trim；对象/数组/null/空白串视为不存在。 */
    public static String textAt(JsonNode root, String path) {
        JsonNode node = at(root, path);
        if (node == null || node.isNull() || node.isMissingNode() || node.isContainerNode()) {
            return null;
        }
        String text = node.asText();
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** 按顺序尝试多个路径，返回第一个非空值。 */
    public static String firstText(JsonNode root, List<String> paths) {
        if (paths == null) {
            return null;
        }
        for (String path : paths) {
            String value = textAt(root, path);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static JsonNode step(JsonNode cur, String segment) {
        JsonNode node = cur;
        int pos = 0;
        while (pos < segment.length()) {
            int bracket = segment.indexOf('[', pos);
            String name = bracket < 0 ? segment.substring(pos) : segment.substring(pos, bracket);
            if (!name.isEmpty()) {
                if (node == null || !node.isObject()) {
                    return null;
                }
                node = node.get(name);
            }
            if (bracket < 0) {
                return node;
            }
            int close = segment.indexOf(']', bracket);
            if (close < 0 || node == null || !node.isArray()) {
                return null;
            }
            int index = parseIndex(segment.substring(bracket + 1, close));
            if (index < 0 || index >= node.size()) {
                return null;
            }
            node = node.get(index);
            pos = close + 1;
        }
        return node;
    }

    private static int parseIndex(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
