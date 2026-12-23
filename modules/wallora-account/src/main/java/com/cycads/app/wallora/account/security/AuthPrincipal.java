package com.cycads.app.wallora.account.security;

import java.util.Set;

/**
 * 当前请求的认证主体。游客没有 userId，只带设备指纹；登录用户带 userId 与角色。
 *
 * <p>个人访问凭证（PAT）认证时额外携带 {@code scopes}（允许的权限点集合）与 {@code tokenId}；
 * 普通账号登录 JWT / 游客的 {@code scopes} 与 {@code tokenId} 均为 null，表示拥有角色完整权限。
 *
 * @param userId   用户 id；游客为 null
 * @param deviceFp 设备指纹；账号登录的请求可为 null
 * @param role     guest | user | admin
 * @param scopes   仅 PAT 使用：凭证授权范围（已与角色权限取交集）；null 表示不限（普通 JWT）
 * @param tokenId  仅 PAT 使用：sys_access_tokens.id；普通 JWT / 游客为 null
 */
public record AuthPrincipal(Long userId, String deviceFp, String role, Set<String> scopes, Long tokenId) {

    public static final String ROLE_GUEST = "guest";
    public static final String ROLE_USER = "user";
    public static final String ROLE_ADMIN = "admin";

    public AuthPrincipal {
        scopes = scopes == null ? null : Set.copyOf(scopes);
    }

    /** 兼容普通 JWT / 游客调用：不带凭证 scope。 */
    public AuthPrincipal(Long userId, String deviceFp, String role) {
        this(userId, deviceFp, role, null, null);
    }

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }

    public boolean isGuest() {
        return ROLE_GUEST.equals(role);
    }

    public boolean isUser() {
        return userId != null && !isGuest();
    }

    /** 是否通过个人访问凭证认证。 */
    public boolean isPersonalAccessToken() {
        return tokenId != null;
    }

    /** 权限点是否受凭证 scopes 限制（普通 JWT 返回 false，表示按角色权限全量放行）。 */
    public boolean isScoped() {
        return scopes != null;
    }

    public boolean allowsPermission(String permission) {
        return scopes == null || (permission != null && scopes.contains(permission));
    }
}
