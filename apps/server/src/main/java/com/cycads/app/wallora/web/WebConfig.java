package com.cycads.app.wallora.web;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.List;

/**
 * Web 层装配：CORS 配置源（Spring Security 与 MVC 共用）与 RBAC 权限拦截器注册。
 *
 * <p>令牌走 Authorization 头，不使用 Cookie，因此不开启 allowCredentials，
 * 避免「允许携带凭据 + 宽泛来源」这类常见配置错误；来源来自显式白名单，生产不使用通配符。
 * 额外放行浏览器扩展页面来源（{@code chrome-extension://*}，ADR-009 Chrome 扩展 Push 通道），
 * 扩展仍需携带有效的管理员 Bearer 令牌才能调用管理接口。
 * 权限拦截器只拦截 {@code /api/admin/**}，按 {@code @RequirePermission} 校验角色权限点。
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final CorsProperties corsProperties;
    private final PermissionInterceptor permissionInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permissionInterceptor).addPathPatterns("/api/admin/**");
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        List<String> origins = corsProperties.allowedOrigins();
        List<String> patterns = new ArrayList<>();
        if (origins != null) {
            patterns.addAll(origins);
        }
        // Chrome 扩展页面 Origin 为 chrome-extension://<扩展ID>（unpacked 扩展 ID 不固定，用模式匹配）
        patterns.add("chrome-extension://*");
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(patterns);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
        config.setExposedHeaders(List.of("X-Request-Id"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
