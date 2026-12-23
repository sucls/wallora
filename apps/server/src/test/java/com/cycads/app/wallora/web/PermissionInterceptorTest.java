package com.cycads.app.wallora.web;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.account.service.RolePermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PermissionInterceptorTest {

    static class DummyHandler {
        @RequirePermission("ingest:run")
        public void push() {
        }

        @RequirePermission("users:manage")
        public void users() {
        }
    }

    private RolePermissionService rolePermissionService;
    private PermissionInterceptor interceptor;
    private final DummyHandler handler = new DummyHandler();

    @BeforeEach
    void setUp() {
        rolePermissionService = mock(RolePermissionService.class);
        interceptor = new PermissionInterceptor(rolePermissionService);
        when(rolePermissionService.permissionsForRole("admin"))
                .thenReturn(Set.of("ingest:run", "users:manage"));
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private boolean preHandle(String method, AuthPrincipal principal) throws Exception {
        AuthContext.set(principal);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/admin/test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handlerMethod = new HandlerMethod(handler, DummyHandler.class.getMethod(method));
        return interceptor.preHandle(request, response, handlerMethod);
    }

    @Test
    void patWithMatchingScopeCanAccessEndpoint() throws Exception {
        AuthPrincipal pat = new AuthPrincipal(1L, null, "admin", Set.of("ingest:run"), 5L);

        assertThat(preHandle("push", pat)).isTrue();
    }

    @Test
    void patCannotAccessEndpointOutsideScopesEvenWhenRoleHasPermission() throws Exception {
        AuthPrincipal pat = new AuthPrincipal(1L, null, "admin", Set.of("ingest:run"), 5L);
        AuthContext.set(pat);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/admin/users");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handlerMethod = new HandlerMethod(handler, DummyHandler.class.getMethod("users"));

        boolean allowed = interceptor.preHandle(request, response, handlerMethod);

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("缺少权限: users:manage");
    }

    @Test
    void normalJwtWithoutScopesStillUsesRolePermissions() throws Exception {
        AuthPrincipal jwt = new AuthPrincipal(1L, null, "admin");

        assertThat(preHandle("users", jwt)).isTrue();
    }

    @Test
    void patScopeDoesNotGrantPermissionMissingFromRole() throws Exception {
        when(rolePermissionService.permissionsForRole("admin")).thenReturn(Set.of("ingest:run"));
        AuthPrincipal pat = new AuthPrincipal(1L, null, "admin", Set.of("users:manage"), 5L);

        assertThat(preHandle("users", pat)).isFalse();
    }
}
