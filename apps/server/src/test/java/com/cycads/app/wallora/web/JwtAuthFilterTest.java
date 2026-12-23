package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AccessTokenService;
import com.cycads.app.wallora.account.service.AuthProperties;
import com.cycads.app.wallora.account.service.TokenService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * JwtAuthFilter 只做认证：解析令牌 → 写入 AuthContext 与 SecurityContext（ROLE_ 权限）。
 * 管理端 401/403 的授权由 SecurityConfig 过滤链负责（真实库冒烟见 LiveAuthTest / 手工 curl）。
 */
class JwtAuthFilterTest {

    private static final AuthProperties PROPS =
            new AuthProperties("test-secret-0123456789abcdef", 3600, 86400, 7200, "wallora", null, null);

    private final TokenService tokenService = new TokenService(PROPS);
    private final JwtAuthFilter filter = new JwtAuthFilter(tokenService);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
        AuthContext.clear();
    }

    private String userToken() {
        return tokenService.issueAccessToken(new AuthPrincipal(9L, null, "user"));
    }

    private String adminToken() {
        return tokenService.issueAccessToken(new AuthPrincipal(1L, null, "admin"));
    }

    private MockHttpServletResponse call(String method, String uri, String authorization, FilterChain chain)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    @Test
    void publicEndpointPassesWithoutTokenAndKeepsContextEmpty() throws Exception {
        AtomicReference<AuthPrincipal> authProbe = new AtomicReference<>();
        AtomicReference<Authentication> securityProbe = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/v1/images", null, (req, res) -> {
            authProbe.set(AuthContext.current().orElse(null));
            securityProbe.set(SecurityContextHolder.getContext().getAuthentication());
        });

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(authProbe.get()).isNull();
        assertThat(securityProbe.get()).isNull();
        assertThat(AuthContext.current()).isEmpty();
    }

    @Test
    void publicEndpointWithInvalidTokenIsTreatedAsAnonymous() throws Exception {
        AtomicReference<AuthPrincipal> probe = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/v1/images", "Bearer garbage",
                (req, res) -> probe.set(AuthContext.current().orElse(null)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(probe.get()).isNull();
    }

    @Test
    void validTokenPopulatesBothContextsAndClearsAfterRequest() throws Exception {
        AtomicReference<AuthPrincipal> authSeen = new AtomicReference<>();
        AtomicReference<String> authoritySeen = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/v1/auth/me", "Bearer " + adminToken(),
                (req, res) -> {
                    authSeen.set(AuthContext.current().orElse(null));
                    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                    List<String> authorities = authentication.getAuthorities().stream()
                            .map(GrantedAuthority::getAuthority).toList();
                    authoritySeen.set(String.join(",", authorities));
                });

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(authSeen.get()).isEqualTo(new AuthPrincipal(1L, null, "admin"));
        assertThat(authoritySeen.get()).isEqualTo("ROLE_ADMIN");
        assertThat(AuthContext.current()).isEmpty();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void userTokenGetsRoleUserAuthority() throws Exception {
        AtomicReference<String> authoritySeen = new AtomicReference<>();
        call("GET", "/api/v1/auth/me", "Bearer " + userToken(), (req, res) -> {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            authoritySeen.set(authentication.getAuthorities().iterator().next().getAuthority());
        });

        assertThat(authoritySeen.get()).isEqualTo("ROLE_USER");
    }

    @Test
    void personalAccessTokenPopulatesScopedPrincipal() throws Exception {
        AccessTokenService accessTokenService = mock(AccessTokenService.class);
        AuthPrincipal pat = new AuthPrincipal(1L, null, "admin", Set.of("ingest:run"), 7L);
        when(accessTokenService.authenticate("wlr_pat_valid")).thenReturn(Optional.of(pat));
        JwtAuthFilter patFilter = new JwtAuthFilter(tokenService, accessTokenService);
        AtomicReference<AuthPrincipal> seen = new AtomicReference<>();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/admin/push");
        request.addHeader("Authorization", "Bearer wlr_pat_valid");
        MockHttpServletResponse response = new MockHttpServletResponse();

        patFilter.doFilter(request, response, (req, res) -> seen.set(AuthContext.current().orElse(null)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isEqualTo(pat);
        assertThat(seen.get().isPersonalAccessToken()).isTrue();
        assertThat(seen.get().scopes()).containsExactly("ingest:run");
        assertThat(AuthContext.current()).isEmpty();
    }

    @Test
    void invalidPersonalAccessTokenIsAnonymous() throws Exception {
        AccessTokenService accessTokenService = mock(AccessTokenService.class);
        when(accessTokenService.authenticate("wlr_pat_invalid")).thenReturn(Optional.empty());
        JwtAuthFilter patFilter = new JwtAuthFilter(tokenService, accessTokenService);
        AtomicReference<AuthPrincipal> seen = new AtomicReference<>();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        request.addHeader("Authorization", "Bearer wlr_pat_invalid");
        MockHttpServletResponse response = new MockHttpServletResponse();

        patFilter.doFilter(request, response, (req, res) -> seen.set(AuthContext.current().orElse(null)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isNull();
    }

    @Test
    void corsPreflightPassesThroughWithoutAuthentication() throws Exception {
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);
        MockHttpServletResponse response = call("OPTIONS", "/api/admin/sources", null,
                (req, res) -> chainCalled.set(true));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chainCalled.get()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
