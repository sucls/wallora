package com.cycads.app.wallora.content.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 内容模块业务异常工厂：静态方法返回带错误码的 {@link BusinessException}。
 */
public final class ContentException {

    private ContentException() {
    }

    /** 领域对象 / 配置校验不合法（图片、分类、标签、命名词库等），错误码 {@link ErrorCode#CONTENT_BAD_REQUEST}。 */
    public static BusinessException illegalArgument(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.CONTENT_BAD_REQUEST, message, args);
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.BAD_REQUEST, message, args);
    }

    public static BusinessException notFound(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.NOT_FOUND, message, args);
    }

    public static BusinessException notPublished() {
        return ErrorFactory.of(ErrorCode.CONTENT_NOT_PUBLISHED);
    }

    public static BusinessException internal(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.INTERNAL, message, args);
    }
}
