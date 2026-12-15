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

import java.time.OffsetDateTime;

/**
 * 账号（users）。角色：{@code user} 普通用户、{@code admin} 管理员；
 * 状态：{@code active} 正常、{@code disabled} 已注销/停用（保留行用于审计与关联数据）。
 *
 * <p>游客不落 users 表，只登记在 devices（设备指纹）；登录注册后才有本行。
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    public static final String ROLE_USER = "user";
    public static final String ROLE_ADMIN = "admin";
    public static final String STATUS_ACTIVE = "active";
    public static final String STATUS_DISABLED = "disabled";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 32, unique = true)
    private String phone;

    @Column(length = 128, unique = true)
    private String email;

    /** BCrypt 哈希；第三方登录或未设密码的账号为 null。绝不记录到日志。 */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(length = 64)
    private String nickname;

    @Column(name = "avatar_key", length = 255)
    private String avatarKey;

    @Column(nullable = false, length = 16)
    private String role = ROLE_USER;

    @Column(nullable = false, length = 16)
    private String status = STATUS_ACTIVE;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    public static User register(String email, String phone, String passwordHash, String nickname) {
        User user = new User();
        user.email = email;
        user.phone = phone;
        user.passwordHash = passwordHash;
        user.nickname = nickname;
        user.role = ROLE_USER;
        user.status = STATUS_ACTIVE;
        user.createdAt = OffsetDateTime.now();
        return user;
    }

    /** 引导管理员：仅在库中尚无该邮箱时创建，角色直接为 admin。 */
    public static User admin(String email, String passwordHash, String nickname) {
        User user = register(email, null, passwordHash, nickname);
        user.role = ROLE_ADMIN;
        return user;
    }

    public boolean isActive() {
        return STATUS_ACTIVE.equals(status);
    }

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }

    /** 注销账号：软停用。已签发的 access token 在 TTL 内仍有效，refresh 立即失效。 */
    public void disable() {
        this.status = STATUS_DISABLED;
    }
}
