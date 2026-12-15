package com.cycads.app.wallora.account.security;

/**
 * 当前请求的认证主体。游客没有 userId，只带设备指纹；登录用户带 userId 与角色。
 *
 * @param userId   用户 id；游客为 null
 * @param deviceFp 设备指纹；账号登录的请求可为 null
 * @param role     guest | user | admin
 */
public record AuthPrincipal(Long userId, String deviceFp, String role) {

    public static final String ROLE_GUEST = "guest";
    public static final String ROLE_USER = "user";
    public static final String ROLE_ADMIN = "admin";

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }

    public boolean isGuest() {
        return ROLE_GUEST.equals(role);
    }

    public boolean isUser() {
        return userId != null && !isGuest();
    }
}
