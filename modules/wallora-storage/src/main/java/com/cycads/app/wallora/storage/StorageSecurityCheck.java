package com.cycads.app.wallora.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 启动期配置校验：签名密钥不得为空；生产环境（prod profile）不得使用开发占位密钥。
 *
 * <p>「配置集中校验、快速失败」——在启动时暴露配置错误，而不是等第一条签名 URL 生成后
 * 才发现密钥是默认值。非 prod 环境允许占位密钥，但会打印告警。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StorageSecurityCheck implements InitializingBean {

    private static final String DEV_PLACEHOLDER = "dev-only-change-me";
    private static final int MIN_SECRET_LENGTH = 16;

    private final StorageProperties properties;
    private final Environment environment;

    @Override
    public void afterPropertiesSet() {
        String secret = properties.signSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("wallora.storage.sign-secret 不能为空，请通过环境变量 WALLORA_SIGN_SECRET 注入");
        }
        boolean prod = environment.acceptsProfiles(Profiles.of("prod"));
        if (prod && (DEV_PLACEHOLDER.equals(secret) || secret.length() < MIN_SECRET_LENGTH)) {
            throw new IllegalStateException(
                    "生产环境 wallora.storage.sign-secret 必须由环境变量注入且长度不少于 " + MIN_SECRET_LENGTH + " 位，当前为占位或过短");
        }
        if (DEV_PLACEHOLDER.equals(secret)) {
            log.warn("正在使用开发占位签名密钥，仅可用于本地环境");
        }
    }
}
