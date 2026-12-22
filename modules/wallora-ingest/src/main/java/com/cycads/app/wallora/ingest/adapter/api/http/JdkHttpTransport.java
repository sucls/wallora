package com.cycads.app.wallora.ingest.adapter.api.http;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 基于 JDK HttpClient 的传输实现，支持声明式适配器所需的 GET / POST、附加请求头与 JSON 请求体。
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
    private static final String DEFAULT_ACCEPT = "application/json, image/*;q=0.9, */*;q=0.5";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final int MAX_RETRIES = 2;
    private static final long MAX_RETRY_AFTER_MS = 10_000L;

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
        return send(new Request("GET", url, Map.of(), null));
    }

    @Override
    public Response send(Request request) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            long waitMs = -1L;
            try {
                HttpRequest req = buildRequest(request);
                HttpResponse<byte[]> r = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
                int code = r.statusCode();
                if (code / 100 == 2) {
                    String contentType = r.headers().firstValue("Content-Type").orElse(null);
                    return new Response(code, r.body(), contentType);
                }
                if (code == 429) {
                    // ADR-009：限速按 Retry-After 退避重试，不当作普通 4xx 直接失败
                    waitMs = retryAfterMillis(r.headers().firstValue("Retry-After").orElse(null), attempt);
                    last = new ApiHttpException("HTTP 429: " + request.url(), 429);
                } else if (code < 500) {
                    // 其他 4xx 不重试：路径不存在/被拒，再试无意义
                    throw new ApiHttpException("HTTP " + code + ": " + request.url(), code);
                } else {
                    last = new ApiHttpException("HTTP " + code + ": " + request.url(), code);
                }
            } catch (ApiHttpException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ApiHttpException("请求被中断: " + request.url(), e);
            } catch (IOException | IllegalArgumentException e) {
                last = new ApiHttpException("请求失败(" + e.getClass().getSimpleName() + "): " + request.url(), e);
            }
            if (waitMs >= 0) {
                sleep(waitMs);
            } else {
                sleepBackoff(attempt);
            }
        }
        throw last == null ? new ApiHttpException("请求失败: " + request.url(), 0) : last;
    }

    private static long retryAfterMillis(String retryAfter, int attempt) {
        if (retryAfter != null && !retryAfter.isBlank()) {
            try {
                long seconds = Long.parseLong(retryAfter.trim());
                return Math.max(0L, Math.min(seconds * 1000L, MAX_RETRY_AFTER_MS));
            } catch (NumberFormatException ignored) {
                // 落到默认退避
            }
        }
        return 500L * (attempt + 1);
    }

    private HttpRequest buildRequest(Request request) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(request.url()))
                .timeout(REQUEST_TIMEOUT)
                .header("User-Agent", userAgent)
                .header("Accept", DEFAULT_ACCEPT);
        // 自定义头用 setHeader，允许覆盖默认 UA / Accept
        for (Map.Entry<String, String> e : request.headers().entrySet()) {
            builder.setHeader(e.getKey(), e.getValue());
        }
        if ("POST".equals(request.method())) {
            if (request.headers().keySet().stream().noneMatch("Content-Type"::equalsIgnoreCase)) {
                builder.header("Content-Type", "application/json");
            }
            HttpRequest.BodyPublisher body = request.body() == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(request.body(), StandardCharsets.UTF_8);
            return builder.POST(body).build();
        }
        return builder.GET().build();
    }

    private static void sleepBackoff(int attempt) {
        sleep(500L * (attempt + 1));
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
