package com.cycads.app.wallora.account.domain;

import com.cycads.app.wallora.account.error.AccountException;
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
@Table(name = "sys_users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    public static final String ROLE_USER = "user";
    public static final String ROLE_ADMIN = "admin";
    public static final String STATUS_ACTIVE = "active";
    public static final String STATUS_DISABLED = "disabled";

    /** 主键（自增）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 手机号（唯一，可空；与 email 至少一个作为登录账号）。 */
    @Column(length = 32, unique = true)
    private String phone;

    /** 邮箱（唯一，可空；与 phone 至少一个作为登录账号）。 */
    @Column(length = 128, unique = true)
    private String email;

    /** 密码哈希（Argon2id；历史数据可能为 BCrypt 前缀 $2a$/$2b$）；第三方登录或未设密码的账号为 null。绝不记录到日志。 */
    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    /** 昵称（展示名，最长 64 字符）。 */
    @Column(length = 64)
    private String nickname;

    /** 头像对象存储 key（非 URL，展示时由存储服务签发）。 */
    @Column(name = "avatar_key", length = 255)
    private String avatarKey;

    /** 角色：{@code user} 普通用户、{@code admin} 管理员。 */
    @Column(nullable = false, length = 16)
    private String role = ROLE_USER;

    /** 账号状态：{@code active} 正常、{@code disabled} 已注销或停用（软删除）。 */
    @Column(nullable = false, length = 16)
    private String status = STATUS_ACTIVE;

    /** 注册时间。 */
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

    /** 登录成功后把遗留哈希（BCrypt）升级为 Argon2id，或用于后续改密。 */
    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** 注销账号：软停用。已签发的 access token 在 TTL 内仍有效，refresh 立即失效。 */
    public void disable() {
        this.status = STATUS_DISABLED;
    }

    /** 恢复启用被停用的账号（管理端操作）。 */
    public void enable() {
        this.status = STATUS_ACTIVE;
    }

    /** 调整角色：编码需符合角色命名规则；角色是否存在由管理端服务层校验。 */
    public void changeRole(String role) {
        String value = role == null ? "" : role.trim();
        if (!value.matches("[a-z][a-z0-9_-]{1,31}")) {
            throw AccountException.illegalArgument("角色编码不合法: " + role);
        }
        this.role = value;
    }

    /** 修改昵称（管理端用户编辑；最长 64 字符，不可为空）。 */
    public void changeNickname(String nickname) {
        String value = nickname == null ? "" : nickname.trim();
        if (value.isEmpty()) {
            throw AccountException.illegalArgument("昵称不可为空");
        }
        if (value.length() > 64) {
            throw AccountException.illegalArgument("昵称不能超过 64 个字符");
        }
        this.nickname = value;
    }
}
