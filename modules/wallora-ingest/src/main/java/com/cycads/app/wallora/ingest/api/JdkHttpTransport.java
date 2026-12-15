package com.cycads.app.wallora.ingest.api;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 基于 JDK HttpClient 的传输实现。
 *
 * <p>约束与站点适配器一致（方案 6.2.1）：
 * <ul>
 *   <li>UA 明示机器人身份（{@code WalloraBot}），不伪装浏览器；</li>
 *   <li>非 2xx 直接失败；4xx 不重试，仅 5xx 与网络异常重试 2 次并退避；</li>
 *   <li>设置连接与请求超时，避免单个慢站点拖住整批采集。</li>
 * </ul>
 */
public class JdkHttpTransport implements HttpTransport {

    public static final String DEFAULT_USER_AGENT = "WalloraBot/1.0 (+https://wallora.example; contact@example.com)";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final int MAX_RETRIES = 2;

    private final HttpClient client;
    private final String userAgent;

    public JdkHttpTransport() {
        this(DEFAULT_USER_AGENT);
    }

    public JdkHttpTransport(String userAgent) {
        this.userAgent = userAgent;
        this.client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public Response get(String url) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(REQUEST_TIMEOUT)
                        .header("User-Agent", userAgent)
                        .header("Accept", "application/json, image/*;q=0.9, */*;q=0.5")
                        .GET()
                        .build();
                HttpResponse<byte[]> r = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
                int code = r.statusCode();
                if (code / 100 == 2) {
                    String contentType = r.headers().firstValue("Content-Type").orElse(null);
                    return new Response(code, r.body(), contentType);
                }
                if (code < 500) {
                    // 4xx 不重试：路径不存在/被拒，再试无意义
                    throw new ApiHttpException("HTTP " + code + ": " + url, code);
                }
                last = new ApiHttpException("HTTP " + code + ": " + url, code);
            } catch (ApiHttpException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ApiHttpException("请求被中断: " + url, e);
            } catch (IOException | IllegalArgumentException e) {
                last = new ApiHttpException("请求失败(" + e.getClass().getSimpleName() + "): " + url, e);
            }
            sleepBackoff(attempt);
        }
        throw last == null ? new ApiHttpException("请求失败: " + url, 0) : last;
    }

    private static void sleepBackoff(int attempt) {
        try {
            Thread.sleep(500L * (attempt + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
