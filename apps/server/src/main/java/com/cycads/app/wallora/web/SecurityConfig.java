package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.service.AccessTokenService;
import com.cycads.app.wallora.account.service.TokenService;
import com.cycads.app.wallora.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Spring Security 无状态过滤链。
 *
 * <p>职责划分：
 * <ul>
 *   <li>{@link JwtAuthFilter} 只做认证：解析 Bearer access token 并写入 {@code SecurityContext}；</li>
 *   <li>本配置负责认证门槛：{@code /api/admin/**} 需已登录（自定义角色也可进入），
 *       具体管理接口按 {@code @RequirePermission} 由 {@code PermissionInterceptor} 做 RBAC 权限点裁决；
 *       公开接口与文件下载放行（需要身份时由业务层从 {@code AuthContext} 取）；</li>
 *   <li>未认证返回 401、已认证但角色不足返回 403，响应体沿用统一的
 *       {@code {"code":..,"message":..,"data":null}} 结构；</li>
 *   <li>无状态会话（不创建 HttpSession）、关闭 CSRF（Bearer 令牌不走 Cookie）、CORS 使用 {@link WebConfig} 的显式来源配置。</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final TokenService tokenService;
    private final AccessTokenService accessTokenService;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/admin/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, ex) ->
                                writeError(response, ErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, ex) ->
                                writeError(response, ErrorCode.FORBIDDEN)))
                .addFilterBefore(new JwtAuthFilter(tokenService, accessTokenService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void writeError(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"code\":" + code.code()
                + ",\"message\":\"" + code.message() + "\",\"data\":null}");
    }
}
