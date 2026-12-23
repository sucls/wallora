package com.cycads.app.wallora.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 个人访问凭证（sys_access_tokens）：用于扩展/发布脚本等代替管理员登录 JWT。
 *
 * <p>只保存明文的 SHA-256 哈希（用于查找与校验）和展示前缀；明文只在创建时返回一次。
 * 权限范围为管理端权限点子集，校验时还会与账号当前角色权限取交集。
 */
@Entity
@Table(name = "sys_access_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccessToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 80)
    private String name;

    /** 列表展示前缀，如 {@code wlr_pat_AbC123…xyz9}。 */
    @Column(name = "token_prefix", nullable = false, length = 24)
    private String tokenPrefix;

    /** 完整凭证的 SHA-256 十六进制摘要，绝不保存明文。 */
    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    /** 授权范围（管理端权限点 key 列表）。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<String> scopes = new ArrayList<>();

    /** 过期时间；null 表示永不过期。 */
    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "last_used_at")
    private OffsetDateTime lastUsedAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public static AccessToken create(Long userId, String name, String tokenPrefix, String tokenHash,
                                     List<String> scopes, OffsetDateTime expiresAt) {
        AccessToken token = new AccessToken();
        token.userId = userId;
        token.name = name;
        token.tokenPrefix = tokenPrefix;
        token.tokenHash = tokenHash;
        token.scopes = scopes == null ? new ArrayList<>() : Collections.unmodifiableList(new ArrayList<>(scopes));
        token.expiresAt = expiresAt;
        token.createdAt = OffsetDateTime.now();
        return token;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired(OffsetDateTime now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }

    public void revoke(OffsetDateTime now) {
        if (this.revokedAt == null) {
            this.revokedAt = now;
        }
    }

    public void touch(OffsetDateTime now) {
        this.lastUsedAt = now;
    }
}
