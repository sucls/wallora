package com.cycads.app.wallora.account.security;

/** 令牌缺失、签名不符、类型错误或已过期。不携带具体原因细节给客户端，细节只进日志/测试。 */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
