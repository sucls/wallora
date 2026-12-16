package com.cycads.app.wallora.account.service;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 密码哈希服务：新密码统一用 Argon2id（Spring Security Crypto + BouncyCastle 实现），
 * 存量 BCrypt 哈希继续可校验，并在登录成功后由 {@link AuthService} 升级为 Argon2id。
 *
 * <p>参数采用 Spring Security 5.8+ 推荐默认值：salt 16、hash 32、parallelism 1、memory 16 MiB、iterations 2。
 * 绝不记录或回显明文密码与哈希。
 */
@Component
public class PasswordService {

    private static final String ARGON2ID_PREFIX = "$argon2id$";

    private final Argon2PasswordEncoder argon2 = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    public String encode(String rawPassword) {
        return argon2.encode(rawPassword);
    }

    /** 校验明文与库内哈希；不支持的哈希格式一律返回 false。 */
    public boolean matches(String rawPassword, String storedHash) {
        if (rawPassword == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        try {
            if (storedHash.startsWith(ARGON2ID_PREFIX)) {
                return argon2.matches(rawPassword, storedHash);
            }
            if (storedHash.startsWith("$2a$") || storedHash.startsWith("$2b$") || storedHash.startsWith("$2y$")) {
                return bcrypt.matches(rawPassword, storedHash);
            }
        } catch (IllegalArgumentException e) {
            return false;
        }
        return false;
    }

    /** 是否需要重新哈希（存量 BCrypt 或未知格式在登录成功后升级）。 */
    public boolean needsUpgrade(String storedHash) {
        return storedHash == null || !storedHash.startsWith(ARGON2ID_PREFIX);
    }
}
