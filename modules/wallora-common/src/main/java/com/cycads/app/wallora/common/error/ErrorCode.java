package com.cycads.app.wallora.common.error;

/**
 * 错误码：按域分段，便于客户端与日志定位。新增时只追加，不复用旧值。
 *
 * <p>每个错误码绑定一个 HTTP 状态码，全局异常处理器据此决定响应状态，
 * 避免「未登录 / 配额耗尽 / 参数错误」全部塌缩成 400，客户端无法区分处理。
 */
public enum ErrorCode {

    /** 通用 */
    BAD_REQUEST(40000, 400, "请求参数不合法"),
    UNAUTHORIZED(40100, 401, "未登录或登录已过期"),
    FORBIDDEN(40300, 403, "无权访问"),
    NOT_FOUND(40400, 404, "资源不存在"),
    INTERNAL(50000, 500, "服务异常"),

    /** 配额 41xxx */
    QUOTA_EXCEEDED(41001, 429, "今日下载额度已用完"),
    UGC_QUOTA_EXCEEDED(41002, 429, "今日投稿额度已用完"),

    /** 内容与权益 42xxx */
    VARIANT_UNAVAILABLE(42001, 403, "当前等级不支持该分辨率"),
    CONTENT_NOT_PUBLISHED(42002, 404, "内容未上架"),
    CONTENT_BAD_REQUEST(42200, 400, "内容参数不合法"),
    UGC_CONFLICT(42201, 409, "投稿状态冲突"),

    /** 采集 43xxx */
    INGEST_SOURCE_DISABLED(43001, 409, "图源已停用"),
    INGEST_ADAPTER_FAILED(43002, 502, "采集失败"),
    INGEST_BAD_REQUEST(43200, 400, "采集参数或配置不合法"),

    /** 账号 44xxx */
    ACCOUNT_BAD_REQUEST(44200, 400, "账号参数不合法"),

    /** 存储 45xxx */
    STORAGE_BAD_REQUEST(45200, 400, "存储参数不合法"),
    STORAGE_IO_FAILED(45201, 500, "存储读写失败"),

    /** 应用发布 46xxx */
    RELEASE_BAD_REQUEST(46200, 400, "应用发布参数不合法"),
    RELEASE_NOT_FOUND(46400, 404, "应用发布版本不存在"),
    RELEASE_CONFLICT(46900, 409, "应用发布版本冲突");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String message() {
        return message;
    }
}
