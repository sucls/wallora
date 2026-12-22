package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import com.cycads.app.wallora.account.service.TokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * 令牌认证过滤器（Spring Security 过滤链中的一环，由 {@link SecurityConfig} 装配）。
 *
 * <p>只负责认证：解析 {@code Authorization: Bearer <accessToken>}，
 * 校验通过后写入 Spring Security 的 {@code SecurityContext}（角色映射为 {@code ROLE_<ROLE>}），
 * 同时桥接写入 {@link AuthContext} 供服务层读取。
 *
 * <p>授权由 Spring Security 的 {@code authorizeHttpRequests} 统一裁决：
 * {@code /api/admin/**} 缺少或无效令牌返回 401，角色不足返回 403；
 * 公开接口令牌缺失/失效按匿名继续，需要身份的接口由业务层抛 401。
 */
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final TokenService tokenService;

    public JwtAuthFilter(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        AuthPrincipal principal = resolvePrincipal(request);
        try {
            if (principal != null) {
                AuthContext.set(principal);
                MDC.put("userId", principal.userId() != null ? String.valueOf(principal.userId()) : "guest");
                if (log.isTraceEnabled()) {
                    log.trace("令牌认证通过: uri={} role={} userId={} deviceFp={}",
                            request.getRequestURI(), principal.role(), principal.userId(), principal.deviceFp());
                }
                var authority = new SimpleGrantedAuthority("ROLE_" + principal.role().toUpperCase(Locale.ROOT));
                var authentication = new UsernamePasswordAuthenticationToken(principal, null, List.of(authority));
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
            chain.doFilter(request, response);
        } finally {
            AuthContext.clear();
            SecurityContextHolder.clearContext();
            MDC.remove("userId");
        }
    }

    private AuthPrincipal resolvePrincipal(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return null;
        }
        try {
            return tokenService.parse(token, TokenService.TYPE_ACCESS).toPrincipal();
        } catch (InvalidTokenException e) {
            // 无效令牌按匿名处理；受保护接口由 Spring Security 返回 401；原因只进日志，不回给客户端
            log.debug("访问令牌无效，按匿名处理: {} {} 原因={}",
                    request.getMethod(), request.getRequestURI(), e.getMessage());
            return null;
        }
    }
}
