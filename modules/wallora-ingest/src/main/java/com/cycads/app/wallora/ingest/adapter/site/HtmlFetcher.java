package com.cycads.app.wallora.ingest.adapter.site;

import java.util.Map;
import java.util.Optional;

/**
 * 站点抓取的底层取数接口：只负责取字符串或字节，不做解析，便于替换与在测试中打桩。
 */
public interface HtmlFetcher {

    /** 取文本，非 2xx 或网络失败抛 {@link IngestFetchException}。 */
    String getText(String url);

    /** 取二进制（图片），非 2xx 或网络失败抛 {@link IngestFetchException}。 */
    byte[] getBytes(String url);

    /** 取文本；用于 robots.txt 这类「取不到就按空处理」的场景，失败返回空而非抛异常。 */
    Optional<String> getTextIfPresent(String url);

    /** 带附加请求头取文本（ADR-009：Cookie / Referer 等）；默认忽略请求头以兼容旧实现。 */
    default String getText(String url, Map<String, String> headers) {
        return getText(url);
    }

    /** 带附加请求头取二进制；默认忽略请求头以兼容旧实现。 */
    default byte[] getBytes(String url, Map<String, String> headers) {
        return getBytes(url);
    }
}
