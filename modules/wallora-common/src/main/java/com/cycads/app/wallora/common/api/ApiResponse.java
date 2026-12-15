package com.cycads.app.wallora.common.api;

/**
 * 统一响应包装。三端（安卓 / PC / 管理端）共用同一外壳，客户端只解一层。
 *
 * @param code    0 表示成功，其余见 {@link com.cycads.app.wallora.common.error.ErrorCode}
 * @param message 面向用户的提示；调试细节进日志，不进响应
 * @param data    业务载荷
 */
public record ApiResponse<T>(int code, String message, T data) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "ok", data);
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}
