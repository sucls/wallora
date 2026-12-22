package com.cycads.app.wallora.storage.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 存储模块业务异常工厂：静态方法返回带错误码的 {@link BusinessException}。
 */
public final class StorageException {

    private StorageException() {
    }

    /** 对象 key / 存储配置不合法，错误码 {@link ErrorCode#STORAGE_BAD_REQUEST}。 */
    public static BusinessException illegalArgument(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.STORAGE_BAD_REQUEST, message, args);
    }

    public static BusinessException illegalArgument(String message, Throwable cause) {
        return ErrorFactory.of(ErrorCode.STORAGE_BAD_REQUEST, message, cause);
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.BAD_REQUEST, message, args);
    }

    public static BusinessException internal(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INTERNAL, message, args);
    }

    public static BusinessException internal(String message, Throwable cause) {
        return ErrorFactory.of(ErrorCode.INTERNAL, message, cause);
    }
}
