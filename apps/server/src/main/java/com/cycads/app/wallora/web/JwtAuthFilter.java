package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import com.cycads.app.wallora.account.service.TokenService;
import com.cycads.app.wallora.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 令牌解析与接口保护过滤器。
 *
 * <p>职责边界：
 * <ul>
 *   <li>解析 {@code Authorization: Bearer <accessToken>} 并写入 {@link AuthContext}；</li>
 *   <li>公开接口（浏览、登录、采集结果查询等）不强制令牌，令牌缺失或失效按匿名处理；
 *       需要身份的接口由控制器调用 {@code AuthContext.require()} 抛 401；</li>
 *   <li>{@code /api/admin/**} 强制 admin 角色：未携带有效令牌返回 401，已登录但非管理员返回 403；</li>
 *   <li>CORS 预检（OPTIONS）直接放行，不要求令牌。</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ADMIN_PREFIX = "/api/admin/";
    private static final String UNAUTHORIZED_BODY = jsonBody(ErrorCode.UNAUTHORIZED);
    private static final String FORBIDDEN_BODY = jsonBody(ErrorCode.FORBIDDEN);

    private final TokenService tokenService;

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
            }
            if (isAdminPath(request) && (principal == null || !principal.isAdmin())) {
                boolean anonymous = principal == null;
                writeReject(response, anonymous ? HttpServletResponse.SC_UNAUTHORIZED : HttpServletResponse.SC_FORBIDDEN,
                        anonymous ? UNAUTHORIZED_BODY : FORBIDDEN_BODY);
                return;
            }
            chain.doFilter(request, response);
        } finally {
            AuthContext.clear();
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
            // 公开接口按匿名继续；管理端接口会因 principal 为空被下方拦截为 401
            return null;
        }
    }

    private static boolean isAdminPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri != null && (uri.equals("/api/admin") || uri.startsWith(ADMIN_PREFIX));
    }

    private static void writeReject(HttpServletResponse response, int status, String body) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(body);
    }

    private static String jsonBody(ErrorCode code) {
        return "{\"code\":" + code.code() + ",\"message\":\"" + code.message() + "\",\"data\":null}";
    }
}
