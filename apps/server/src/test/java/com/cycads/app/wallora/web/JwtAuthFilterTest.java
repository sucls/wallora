package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AuthProperties;
import com.cycads.app.wallora.account.service.TokenService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthFilterTest {

    private static final AuthProperties PROPS =
            new AuthProperties("test-secret-0123456789abcdef", 3600, 86400, 7200, "wallora", null, null);

    private final TokenService tokenService = new TokenService(PROPS);
    private final JwtAuthFilter filter = new JwtAuthFilter(tokenService);

    private String userToken() {
        return tokenService.issueAccessToken(new AuthPrincipal(9L, null, "user"));
    }

    private String adminToken() {
        return tokenService.issueAccessToken(new AuthPrincipal(1L, null, "admin"));
    }

    private String guestToken() {
        return tokenService.issueAccessToken(new AuthPrincipal(null, "device-fp-1234567890", "guest"));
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
        AtomicReference<AuthContextProbe> probe = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/v1/images", null,
                (req, res) -> probe.set(new AuthContextProbe(AuthContext.current().orElse(null))));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(probe.get().principal()).isNull();
        assertThat(AuthContext.current()).isEmpty();
    }

    @Test
    void publicEndpointWithInvalidTokenIsTreatedAsAnonymous() throws Exception {
        AtomicReference<AuthContextProbe> probe = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/v1/images", "Bearer garbage",
                (req, res) -> probe.set(new AuthContextProbe(AuthContext.current().orElse(null))));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(probe.get().principal()).isNull();
    }

    @Test
    void validTokenPopulatesContextDuringRequestAndClearsAfter() throws Exception {
        AtomicReference<AuthPrincipal> seen = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/v1/auth/me", "Bearer " + userToken(),
                (req, res) -> seen.set(AuthContext.current().orElse(null)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isEqualTo(new AuthPrincipal(9L, null, "user"));
        assertThat(AuthContext.current()).isEmpty();
    }

    @Test
    void adminEndpointRejectsMissingOrInvalidTokenWith401() throws Exception {
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);
        FilterChain chain = (req, res) -> chainCalled.set(true);

        MockHttpServletResponse missing = call("GET", "/api/admin/sources", null, chain);
        MockHttpServletResponse invalid = call("GET", "/api/admin/sources", "Bearer not-a-token", chain);

        assertThat(missing.getStatus()).isEqualTo(401);
        assertThat(missing.getContentAsString(StandardCharsets.UTF_8)).contains("\"code\":40100");
        assertThat(invalid.getStatus()).isEqualTo(401);
        assertThat(chainCalled.get()).isFalse();
    }

    @Test
    void adminEndpointRejectsNonAdminTokensWith403() throws Exception {
        FilterChain chain = (req, res) -> {
            throw new AssertionError("不应进入控制器");
        };

        MockHttpServletResponse user = call("GET", "/api/admin/sources", "Bearer " + userToken(), chain);
        MockHttpServletResponse guest = call("GET", "/api/admin/sources", "Bearer " + guestToken(), chain);

        assertThat(user.getStatus()).isEqualTo(403);
        assertThat(user.getContentAsString(StandardCharsets.UTF_8)).contains("\"code\":40300");
        assertThat(guest.getStatus()).isEqualTo(403);
    }

    @Test
    void adminEndpointAllowsAdminToken() throws Exception {
        AtomicReference<AuthPrincipal> seen = new AtomicReference<>();
        MockHttpServletResponse response = call("GET", "/api/admin/sources", "Bearer " + adminToken(),
                (req, res) -> seen.set(AuthContext.current().orElse(null)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isNotNull();
        assertThat(seen.get().isAdmin()).isTrue();
    }

    @Test
    void corsPreflightIsNeverBlocked() throws Exception {
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);
        MockHttpServletResponse response = call("OPTIONS", "/api/admin/sources", null,
                (req, res) -> chainCalled.set(true));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chainCalled.get()).isTrue();
    }

    private record AuthContextProbe(AuthPrincipal principal) {
    }
}
