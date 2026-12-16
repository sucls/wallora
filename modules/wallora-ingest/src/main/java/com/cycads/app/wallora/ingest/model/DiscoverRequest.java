package com.cycads.app.wallora.ingest.model;

/**
 * 发现请求：一次检索/一次目录扫描/一批生成任务。
 *
 * @param query      关键词；目录型可为路径，生成型可为风格主题
 * @param maxResults 本次上限，防止单次发现过度扩张
 * @param cursor     分页游标，null 表示首页
 */
public record DiscoverRequest(
        String query,
        int maxResults,
        String cursor
) {
    public static DiscoverRequest of(String query, int maxResults) {
        return new DiscoverRequest(query, maxResults, null);
    }
}
