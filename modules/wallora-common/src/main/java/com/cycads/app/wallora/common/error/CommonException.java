package com.cycads.app.wallora.common.error;

/**
 * 通用业务异常工厂（接入层 / 兜底场景）：静态方法直接返回带错误码的 {@link BusinessException}。
 */
public final class CommonException {

    private CommonException() {
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.BAD_REQUEST, message, args);
    }

    public static BusinessException unauthorized(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.UNAUTHORIZED, message, args);
    }

    public static BusinessException unauthorized() {
        return ErrorFactory.of(ErrorCode.UNAUTHORIZED);
    }

    public static BusinessException forbidden(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.FORBIDDEN, message, args);
    }

    public static BusinessException notFound(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.NOT_FOUND, message, args);
    }

    public static BusinessException internal(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INTERNAL, message, args);
    }

    public static BusinessException internal(String message, Throwable cause) {
        return ErrorFactory.of(ErrorCode.INTERNAL, message, cause);
    }
}
