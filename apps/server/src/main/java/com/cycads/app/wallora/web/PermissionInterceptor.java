package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.account.service.RolePermissionService;
import com.cycads.app.wallora.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * 管理端接口权限拦截器（RBAC）：按方法/类上的 {@link RequirePermission} 校验当前账号角色权限点。
 *
 * <p>规则：
 * <ul>
 *   <li>仅拦截 {@code /api/admin/**}；认证已由 Spring Security 过滤链（需登录）完成；</li>
 *   <li>解析方法注解优先，其次类注解；多个权限点为「任一满足」；</li>
 *   <li>{@code /api/admin/**} 下未声明权限注解的接口默认拒绝（403），避免新增接口漏授权。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PermissionInterceptor implements HandlerInterceptor {

    private final RolePermissionService rolePermissionService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String uri = request.getRequestURI();
        if (!uri.startsWith("/api/admin/")) {
            return true;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        RequirePermission required = handlerMethod.getMethodAnnotation(RequirePermission.class);
        if (required == null) {
            required = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), RequirePermission.class);
        }
        AuthPrincipal principal = AuthContext.current().orElse(null);
        if (principal == null) {
            log.warn("管理接口缺少登录身份: {} {}", request.getMethod(), uri);
            write(response, ErrorCode.UNAUTHORIZED, ErrorCode.UNAUTHORIZED.message());
            return false;
        }
        if (required == null || required.value().length == 0) {
            log.warn("管理接口未声明权限点，已默认拒绝: {} {} handler={}",
                    request.getMethod(), uri, handlerMethod.getMethod().getName());
            write(response, ErrorCode.FORBIDDEN, "该管理接口未声明权限点，默认拒绝访问");
            return false;
        }
        Set<String> owned = rolePermissionService.permissionsForRole(principal.role());
        for (String permission : required.value()) {
            if (owned.contains(permission) && principal.allowsPermission(permission)) {
                if (log.isTraceEnabled()) {
                    log.trace("权限校验通过: {} {} userId={} role={} tokenId={} permission={}",
                            request.getMethod(), uri, principal.userId(), principal.role(),
                            principal.tokenId(), permission);
                }
                return true;
            }
        }
        log.warn("权限校验失败: {} {} userId={} role={} tokenId={} 需要={}",
                request.getMethod(), uri, principal.userId(), principal.role(), principal.tokenId(),
                String.join(" 或 ", required.value()));
        write(response, ErrorCode.FORBIDDEN, "缺少权限: " + String.join(" 或 ", required.value()));
        return false;
    }

    private static void write(HttpServletResponse response, ErrorCode code, String message) throws IOException {
        response.setStatus(code.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        String safe = message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"code\":" + code.code() + ",\"message\":\"" + safe + "\",\"data\":null}");
    }
}
