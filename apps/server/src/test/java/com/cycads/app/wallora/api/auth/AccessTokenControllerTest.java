package com.cycads.app.wallora.api.auth;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AccessTokenService;
import com.cycads.app.wallora.account.service.PermissionCatalog;
import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccessTokenControllerTest {

    private AccessTokenService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(AccessTokenService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AccessTokenController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private static AccessTokenService.TokenView view(String status) {
        return new AccessTokenService.TokenView(3L, "Chrome 扩展推送", "wlr_pat_abc123…wxyz",
                List.of("ingest:run"), OffsetDateTime.now().plusDays(30), null,
                OffsetDateTime.now(), null, status);
    }

    @Test
    void listReturnsOwnTokensForJwtSession() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "admin"));
        when(service.list(9L)).thenReturn(List.of(view("active")));

        mvc.perform(get("/api/v1/auth/access-tokens"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Chrome 扩展推送"))
                .andExpect(jsonPath("$.data[0].tokenPrefix").value("wlr_pat_abc123…wxyz"))
                .andExpect(jsonPath("$.data[0].status").value("active"));
    }

    @Test
    void scopesEndpointReturnsAvailableScopes() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "admin"));
        when(service.availableScopes(9L)).thenReturn(List.of(
                new PermissionCatalog.Def("ingest:run", "采集任务", "发起采集", "推送图片")));

        mvc.perform(get("/api/v1/auth/access-tokens/scopes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].key").value("ingest:run"));
    }

    @Test
    void createReturnsPlainTokenOnce() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "admin"));
        AccessTokenService.CreatedToken created =
                new AccessTokenService.CreatedToken(view("active"), "wlr_pat_plain-once");
        when(service.create(eq(9L), eq("Chrome 扩展推送"), eq(List.of("ingest:run")), eq(90)))
                .thenReturn(created);

        mvc.perform(post("/api/v1/auth/access-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Chrome 扩展推送\",\"scopes\":[\"ingest:run\"],\"expiresInDays\":90}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.plainToken").value("wlr_pat_plain-once"))
                .andExpect(jsonPath("$.data.token.tokenPrefix").value("wlr_pat_abc123…wxyz"));
    }

    @Test
    void revokeDelegatesToOwnToken() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "admin"));

        mvc.perform(delete("/api/v1/auth/access-tokens/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(service).revoke(9L, 3L);
    }

    @Test
    void personalAccessTokenCannotManageTokens() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "admin", Set.of("ingest:run"), 7L));

        mvc.perform(get("/api/v1/auth/access-tokens"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("访问凭证管理需要使用管理员登录会话"));
        mvc.perform(post("/api/v1/auth/access-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"scopes\":[\"ingest:run\"],\"expiresInDays\":90}"))
                .andExpect(status().isUnauthorized());
        verify(service, org.mockito.Mockito.never()).list(any());
    }

    @Test
    void guestCannotManageTokens() throws Exception {
        AuthContext.set(new AuthPrincipal(null, "device-fp-1234567890", "guest"));

        mvc.perform(get("/api/v1/auth/access-tokens"))
                .andExpect(status().isUnauthorized());
    }
}
