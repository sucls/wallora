package com.cycads.app.wallora.ingest.adapter.site;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * 基于 JDK HttpClient 的抓取实现。
 *
 * <p>三条约束：
 * <ul>
 *   <li>固定 UA 标识机器人身份，不伪装浏览器（伪装在条款层面更不利）；</li>
 *   <li>非 2xx 直接失败，不把登录页/挑战页当内容解析；</li>
 *   <li>仅对 5xx 与网络异常重试，4xx 不重试（重试 403/404 只会加重对方站点负担）。</li>
 * </ul>
 *
 * <p>ADR-009：支持按请求附加 headers（配置里的 Cookie / Referer 等，由 SiteAdapter 解析 ${ENV} 后传入）；
 * robots.txt 请求不带这些请求头。
 */
public class JsoupHtmlFetcher implements HtmlFetcher {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_RETRIES = 2;

    private final HttpClient client;
    private final String userAgent;

    public JsoupHtmlFetcher(String userAgent) {
        this.userAgent = userAgent;
        this.client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getText(String url) {
        return getText(url, Map.of());
    }

    @Override
    public String getText(String url, Map<String, String> headers) {
        HttpResponse<String> r = send(url, HttpResponse.BodyHandlers.ofString(), headers);
        return r.body();
    }

    @Override
    public byte[] getBytes(String url) {
        return getBytes(url, Map.of());
    }

    @Override
    public byte[] getBytes(String url, Map<String, String> headers) {
        HttpResponse<byte[]> r = send(url, HttpResponse.BodyHandlers.ofByteArray(), headers);
        return r.body();
    }

    @Override
    public Optional<String> getTextIfPresent(String url) {
        try {
            HttpResponse<String> r = sendOnce(url, HttpResponse.BodyHandlers.ofString(), Map.of());
            return r.statusCode() / 100 == 2 ? Optional.of(r.body()) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private <T> HttpResponse<T> send(String url, HttpResponse.BodyHandler<T> handler, Map<String, String> headers) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                HttpResponse<T> r = sendOnce(url, handler, headers);
                int code = r.statusCode();
                if (code / 100 == 2) {
                    return r;
                }
                // 4xx 不重试：路径不存在/被拒，再试无意义
                if (code < 500) {
                    throw new IngestFetchException("HTTP " + code + ": " + url);
                }
                last = new IngestFetchException("HTTP " + code + ": " + url);
            } catch (IngestFetchException e) {
                throw e;
            } catch (RuntimeException e) {
                last = e;
            }
            sleepBackoff(attempt);
        }
        throw last == null ? new IngestFetchException("抓取失败: " + url) : last;
    }

    private <T> HttpResponse<T> sendOnce(String url, HttpResponse.BodyHandler<T> handler,
                                         Map<String, String> headers) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("User-Agent", userAgent)
                    .header("Accept", "*/*")
                    .GET();
            if (headers != null) {
                headers.forEach((k, v) -> {
                    if (k != null && !k.isBlank() && v != null) {
                        builder.header(k, v);
                    }
                });
            }
            return client.send(builder.build(), handler);
        } catch (IOException e) {
            throw new IngestFetchException("网络错误: " + url, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IngestFetchException("抓取被中断: " + url, e);
        }
    }

    private void sleepBackoff(int attempt) {
        try {
            Thread.sleep(300L * (attempt + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
