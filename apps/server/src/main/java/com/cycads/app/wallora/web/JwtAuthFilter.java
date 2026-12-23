package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import com.cycads.app.wallora.account.service.AccessTokenService;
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
    private final AccessTokenService accessTokenService;

    /** 测试/无凭证场景兼容构造（不识别 PAT）。 */
    public JwtAuthFilter(TokenService tokenService) {
        this(tokenService, null);
    }

    /**
     * 同时支持普通 JWT 与个人访问凭证（wlr_pat_ 前缀）：PAT 支持独立吊销与 scopes 限制，
     * 其余 Bearer 令牌仍按原 JWT 逻辑解析。
     */
    @org.springframework.beans.factory.annotation.Autowired
    public JwtAuthFilter(TokenService tokenService, AccessTokenService accessTokenService) {
        this.tokenService = tokenService;
        this.accessTokenService = accessTokenService;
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
                    log.trace("令牌认证通过: uri={} role={} userId={} deviceFp={} tokenId={} scoped={}",
                            request.getRequestURI(), principal.role(), principal.userId(), principal.deviceFp(),
                            principal.tokenId(), principal.isScoped());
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
        if (token.startsWith(AccessTokenService.TOKEN_PREFIX)) {
            if (accessTokenService == null) {
                return null;
            }
            try {
                AuthPrincipal principal = accessTokenService.authenticate(token).orElse(null);
                if (principal == null) {
                    log.debug("访问凭证无效、过期或已吊销，按匿名处理: {} {}",
                            request.getMethod(), request.getRequestURI());
                }
                return principal;
            } catch (RuntimeException e) {
                log.warn("校验访问凭证异常，按匿名处理: {} {} 原因={}",
                        request.getMethod(), request.getRequestURI(), e.getMessage());
                return null;
            }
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
