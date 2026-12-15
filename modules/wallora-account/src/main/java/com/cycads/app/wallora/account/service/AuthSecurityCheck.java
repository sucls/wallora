package com.cycads.app.wallora.account.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 启动期校验：JWT 密钥不得为空；prod profile 下不得使用开发占位值或过短密钥（HS256 建议 ≥32 字节）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthSecurityCheck implements InitializingBean {

    private static final int MIN_PROD_SECRET_LENGTH = 32;

    private final AuthProperties properties;
    private final Environment environment;

    @Override
    public void afterPropertiesSet() {
        String secret = properties.secret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("wallora.auth.secret 不能为空，请通过环境变量 WALLORA_AUTH_SECRET 注入");
        }
        boolean prod = environment.acceptsProfiles(Profiles.of("prod"));
        if (prod && (properties.usesDevSecret() || secret.length() < MIN_PROD_SECRET_LENGTH)) {
            throw new IllegalStateException("生产环境 wallora.auth.secret 必须由环境变量注入且长度不少于 "
                    + MIN_PROD_SECRET_LENGTH + " 位，当前为占位或过短");
        }
        if (properties.usesDevSecret()) {
            log.warn("正在使用开发占位 JWT 密钥，仅可用于本地环境");
        }
    }
}
