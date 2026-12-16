package com.cycads.app.wallora.ingest.adapter.site;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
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
        HttpResponse<String> r = send(url, HttpResponse.BodyHandlers.ofString());
        return r.body();
    }

    @Override
    public byte[] getBytes(String url) {
        HttpResponse<byte[]> r = send(url, HttpResponse.BodyHandlers.ofByteArray());
        return r.body();
    }

    @Override
    public Optional<String> getTextIfPresent(String url) {
        try {
            HttpResponse<String> r = sendOnce(url, HttpResponse.BodyHandlers.ofString());
            return r.statusCode() / 100 == 2 ? Optional.of(r.body()) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private <T> HttpResponse<T> send(String url, HttpResponse.BodyHandler<T> handler) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                HttpResponse<T> r = sendOnce(url, handler);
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

    private <T> HttpResponse<T> sendOnce(String url, HttpResponse.BodyHandler<T> handler) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("User-Agent", userAgent)
                    .header("Accept", "*/*")
                    .GET()
                    .build();
            return client.send(req, handler);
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
