package com.cycads.app.wallora.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 请求 ID 过滤器：优先沿用上游传入的 X-Request-Id，否则生成；
 * 写入 MDC 供日志输出与响应头双向下发，便于按 ID 串联一次调用。
 *
 * <p>只接受合法字符（字母数字与短横线，长度 8–64），避免日志注入与超长头。
 * 请求开始 / 结束在 TRACE 级别记录（方法、路径、状态码、耗时），耗时超过阈值的请求在 WARN 级别记录。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    private static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
    private static final long SLOW_REQUEST_MS = 2000L;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String requestId = (incoming != null && SAFE.matcher(incoming).matches())
                ? incoming
                : UUID.randomUUID().toString();
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        long startNanos = System.nanoTime();
        if (log.isTraceEnabled()) {
            log.trace("请求开始: {} {} client={}", request.getMethod(), request.getRequestURI(), request.getRemoteAddr());
        }
        try {
            chain.doFilter(request, response);
        } finally {
            long costMs = (System.nanoTime() - startNanos) / 1_000_000L;
            String uri = request.getRequestURI();
            if (costMs >= SLOW_REQUEST_MS && !uri.startsWith("/actuator/health")) {
                log.warn("慢请求: {} {} -> {} 耗时 {}ms", request.getMethod(), uri, response.getStatus(), costMs);
            }
            if (log.isTraceEnabled()) {
                log.trace("请求结束: {} {} -> {} 耗时 {}ms",
                        request.getMethod(), uri, response.getStatus(), costMs);
            }
            MDC.remove(MDC_KEY);
        }
    }
}
