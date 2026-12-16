package com.cycads.app.wallora.ingest.adapter.api.http;

/**
 * API 请求失败（非 2xx 或网络异常）。由管道记入 {@code ingest_items.last_error}，不向上冒泡为 500。
 */
public class ApiHttpException extends RuntimeException {

    private final int status;

    public ApiHttpException(String message, int status) {
        super(message);
        this.status = status;
    }

    public ApiHttpException(String message, Throwable cause) {
        super(message, cause);
        this.status = 0;
    }

    /** HTTP 状态码；网络异常时为 0。 */
    public int status() {
        return status;
    }
}
