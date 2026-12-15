package com.cycads.app.wallora.ingest.api;

import java.nio.charset.StandardCharsets;

/**
 * API 型适配器的 HTTP 传输抽象（仅 GET，JSON 与二进制共用）。
 *
 * <p>抽出接口是为了让适配器的解析逻辑可离线测试：测试注入桩实现，不访问真实接口、不消耗来源配额。
 */
public interface HttpTransport {

    record Response(int status, byte[] body, String contentType) {

        public boolean ok() {
            return status >= 200 && status < 300;
        }

        public String text() {
            return body == null ? "" : new String(body, StandardCharsets.UTF_8);
        }
    }

    /** 发起 GET；非 2xx 或网络异常抛 {@link ApiHttpException}。 */
    Response get(String url);
}
