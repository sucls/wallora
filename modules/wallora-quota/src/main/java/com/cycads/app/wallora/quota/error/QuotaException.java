package com.cycads.app.wallora.quota.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 配额模块业务异常工厂：静态方法返回带错误码的 {@link BusinessException}。
 */
public final class QuotaException {

    private QuotaException() {
    }

    public static BusinessException quotaExceeded(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.QUOTA_EXCEEDED, message, args);
    }

    public static BusinessException variantUnavailable(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.VARIANT_UNAVAILABLE, message, args);
    }
}
