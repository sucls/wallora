package com.cycads.app.wallora.account.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 认证与令牌配置（{@code wallora.auth}）。
 *
 * <p>密钥只从环境变量注入（{@code WALLORA_AUTH_SECRET}），生产 profile 下拒绝开发占位值。
 * 引导管理员只在首个环境部署时使用：配置了邮箱与密码且该邮箱尚未注册时创建 admin 账号，
 * 不在代码或迁移脚本里写死任何默认口令。
 */
@ConfigurationProperties(prefix = "wallora.auth")
public record AuthProperties(
        String secret,
        long accessTtlSeconds,
        long refreshTtlSeconds,
        long guestTtlSeconds,
        String issuer,
        String bootstrapAdminEmail,
        String bootstrapAdminPassword
) {
    public static final String DEV_PLACEHOLDER = "dev-only-change-me";

    public AuthProperties {
        secret = (secret == null || secret.isBlank()) ? DEV_PLACEHOLDER : secret;
        accessTtlSeconds = accessTtlSeconds <= 0 ? 7200 : accessTtlSeconds;
        refreshTtlSeconds = refreshTtlSeconds <= 0 ? 2592000 : refreshTtlSeconds;
        guestTtlSeconds = guestTtlSeconds <= 0 ? 604800 : guestTtlSeconds;
        issuer = (issuer == null || issuer.isBlank()) ? "wallora" : issuer;
        bootstrapAdminEmail = blankToNull(bootstrapAdminEmail);
        bootstrapAdminPassword = blankToNull(bootstrapAdminPassword);
    }

    public boolean hasBootstrapAdmin() {
        return bootstrapAdminEmail != null && bootstrapAdminPassword != null;
    }

    /** 当前环境是否仍在使用仓库里的开发占位密钥。 */
    public boolean usesDevSecret() {
        return DEV_PLACEHOLDER.equals(secret);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
