package com.cycads.app.wallora.account.error;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.common.error.ErrorFactory;

/**
 * 账号模块业务异常工厂：静态方法返回带错误码的 {@link BusinessException}。
 */
public final class AccountException {

    private AccountException() {
    }

    /** 账号领域参数 / 不变量不合法（角色编码、昵称等），错误码 {@link ErrorCode#ACCOUNT_BAD_REQUEST}。 */
    public static BusinessException illegalArgument(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.ACCOUNT_BAD_REQUEST, message, args);
    }

    public static BusinessException badRequest(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.BAD_REQUEST, message, args);
    }

    public static BusinessException unauthorized() {
        return ErrorFactory.of(ErrorCode.UNAUTHORIZED);
    }

    public static BusinessException unauthorized(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.UNAUTHORIZED, message, args);
    }

    public static BusinessException notFound(String message, Object... args) {
        return ErrorFactory.of(ErrorCode.NOT_FOUND, message, args);
    }
}
