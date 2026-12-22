package com.cycads.app.wallora.ingest.adapter.api.http;

import com.cycads.app.wallora.ingest.error.IngestException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/**
 * API 型适配器的 HTTP 传输抽象（JSON 与二进制共用）。
 *
 * <p>抽出接口是为了让适配器的解析逻辑可离线测试：测试注入桩实现，不访问真实接口、不消耗来源配额。
 */
public interface HttpTransport {

    /**
     * 一次 HTTP 请求。
     *
     * @param method  GET / POST（其余方法由实现拒绝）
     * @param url     完整地址，已含 query string
     * @param headers 附加请求头，不含默认 UA / Accept；可覆盖默认值
     * @param body    POST 请求体（JSON 文本），GET 时为 null
     */
    record Request(String method, String url, Map<String, String> headers, String body) {

        public Request {
            method = (method == null || method.isBlank()) ? "GET" : method.toUpperCase(Locale.ROOT);
            if (url == null || url.isBlank()) {
                throw IngestException.illegalArgument("请求 URL 不可为空");
            }
            headers = headers == null ? Map.of() : Map.copyOf(headers);
        }

        public static Request get(String url, Map<String, String> headers) {
            return new Request("GET", url, headers, null);
        }
    }

    record Response(int status, byte[] body, String contentType) {

        public boolean ok() {
            return status >= 200 && status < 300;
        }

        public String text() {
            return body == null ? "" : new String(body, StandardCharsets.UTF_8);
        }
    }

    /** 发起 GET（等价于无附加头、无请求体的 {@code send}）。 */
    Response get(String url);

    /**
     * 发起请求。默认实现只支持「无附加头、无请求体的 GET」，使既有适配器与测试桩
     * 只需实现 {@link #get(String)} 即可编译；支持声明式 API 适配器的传输实现必须覆盖本方法。
     */
    default Response send(Request request) {
        if ("GET".equals(request.method()) && request.headers().isEmpty() && request.body() == null) {
            return get(request.url());
        }
        throw new UnsupportedOperationException("该传输实现不支持: " + request.method() + " " + request.url());
    }
}
