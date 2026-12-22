package com.cycads.app.wallora.ingest.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 采集模块业务异常工厂：静态方法返回带错误码的 {@link BusinessException}。
 *
 * <p>示例：{@code throw IngestException.illegalArgument("分页游标非法（应为页码/偏移量）", cursor);}
 */
public final class IngestException {

    private IngestException() {
    }

    /** 采集配置 / 适配器参数 / 分页游标不合法，错误码 {@link ErrorCode#INGEST_BAD_REQUEST}。 */
    public static BusinessException illegalArgument(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INGEST_BAD_REQUEST, message, args);
    }

    public static BusinessException illegalArgument(String message, Throwable cause) {
        return ErrorFactory.of(ErrorCode.INGEST_BAD_REQUEST, message, cause);
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.BAD_REQUEST, message, args);
    }
}
