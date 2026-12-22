package com.cycads.app.wallora.account.security;

import com.cycads.app.wallora.account.error.AccountException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;

import java.util.Optional;

/**
 * 请求级认证上下文：由鉴权过滤器在请求进入时写入、在 finally 中清理。
 *
 * <p>线程复用（Servlet 线程池）场景下必须保证清理，否则会把上一个请求的身份带给下一个请求。
 */
public final class AuthContext {

    private static final ThreadLocal<AuthPrincipal> HOLDER = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(AuthPrincipal principal) {
        HOLDER.set(principal);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static Optional<AuthPrincipal> current() {
        return Optional.ofNullable(HOLDER.get());
    }

    /** 任意已识别身份（游客或登录用户）；未携带有效令牌抛 401。 */
    public static AuthPrincipal require() {
        return current().orElseThrow(() -> AccountException.unauthorized());
    }

    /** 必须是已登录账号（游客 token 不满足）；否则抛 401。 */
    public static Long requireUserId() {
        AuthPrincipal principal = require();
        if (principal.userId() == null) {
            throw AccountException.unauthorized("需要登录账号");
        }
        return principal.userId();
    }
}
