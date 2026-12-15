package com.cycads.app.wallora.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * CORS 配置：只允许显式来源，生产不得使用通配符（*）。
 *
 * @param allowedOrigins 允许的来源，逗号分隔后绑定为列表
 */
@ConfigurationProperties(prefix = "wallora.web.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }
}
