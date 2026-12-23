package com.cycads.app.wallora.pipeline.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 采集编排（管道 / 任务 / 图源 / Push）业务异常工厂：静态方法返回带错误码的 {@link BusinessException}。
 */
public final class PipelineException {

    private PipelineException() {
    }

    /** 图源配置 / 适配器定义不合法，错误码 {@link ErrorCode#INGEST_BAD_REQUEST}。 */
    public static BusinessException illegalArgument(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INGEST_BAD_REQUEST, message, args);
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.BAD_REQUEST, message, args);
    }

    public static BusinessException notFound(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.NOT_FOUND, message, args);
    }

    public static BusinessException conflict(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.UGC_CONFLICT, message, args);
    }

    public static BusinessException quotaExceeded(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.UGC_QUOTA_EXCEEDED, message, args);
    }

    public static BusinessException sourceDisabled(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INGEST_SOURCE_DISABLED, message, args);
    }

    public static BusinessException adapterFailed(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INGEST_ADAPTER_FAILED, message, args);
    }

    public static BusinessException internal(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INTERNAL, message, args);
    }
}
