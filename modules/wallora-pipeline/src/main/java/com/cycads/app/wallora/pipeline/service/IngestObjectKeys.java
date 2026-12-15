package com.cycads.app.wallora.pipeline.service;

/**
 * 入库对象 key 规则（方案 7.7）。key 自带 {@code images/}、{@code raw/} 前缀，
 * 本地存储根指向 {@code data/}，OSS 迁移时 key 结构不变。
 */
final class IngestObjectKeys {

    private IngestObjectKeys() {
    }

    /** 原图：images/{source}/{externalId}/original.{ext} */
    static String original(String source, String externalId, String contentType) {
        return "images/" + safeSegment(source) + "/" + safeSegment(externalId) + "/original." + extension(contentType);
    }

    /** 原始响应留档：raw/{source}/{externalId}.json（供规则变更后重放） */
    static String raw(String source, String externalId) {
        return "raw/" + safeSegment(source) + "/" + safeSegment(externalId) + ".json";
    }

    static String extension(String contentType) {
        String ct = contentType == null ? "" : contentType.toLowerCase();
        if (ct.startsWith("image/png")) {
            return "png";
        }
        if (ct.startsWith("image/webp")) {
            return "webp";
        }
        if (ct.startsWith("image/gif")) {
            return "gif";
        }
        if (ct.startsWith("image/avif")) {
            return "avif";
        }
        return "jpg";
    }

    /** object key 段安全处理：禁止路径穿越字符与空白，避免落到存储根目录之外。 */
    static String safeSegment(String raw) {
        String s = raw == null ? "" : raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (s.isBlank() || s.equals(".") || s.equals("..")) {
            s = "_";
        }
        return s.length() <= 100 ? s : s.substring(0, 100);
    }
}
