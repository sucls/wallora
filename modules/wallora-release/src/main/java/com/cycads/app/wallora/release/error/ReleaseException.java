package com.cycads.app.wallora.release.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 应用发布模块异常：统一映射到 46xxx 错误码段。
 */
public final class ReleaseException {

    private ReleaseException() {
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.RELEASE_BAD_REQUEST, message, args);
    }

    public static BusinessException notFound(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.RELEASE_NOT_FOUND, message, args);
    }

    public static BusinessException conflict(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.RELEASE_CONFLICT, message, args);
    }
}
