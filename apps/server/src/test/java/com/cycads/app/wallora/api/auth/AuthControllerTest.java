package com.cycads.app.wallora.api.auth;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AuthService;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest {

    private AuthService authService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(authService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private static AuthService.AuthTokens tokens(String role, Long userId, String deviceFp) {
        return new AuthService.AuthTokens("access-token", "user".equals(role) ? "refresh-token" : null,
                "Bearer", 3600, role, userId, deviceFp);
    }

    @Test
    void guestEndpointPassesDeviceFingerprintAndClientIp() throws Exception {
        when(authService.guest("device-fp-1234567890", "10.1.2.3"))
                .thenReturn(tokens("guest", null, "device-fp-1234567890"));

        mvc.perform(post("/api/v1/auth/guest")
                        .with(request -> {
                            request.setRemoteAddr("10.1.2.3");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceFp\":\"device-fp-1234567890\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("guest"))
                .andExpect(jsonPath("$.data.accessToken").value("access-token"));

        verify(authService).guest("device-fp-1234567890", "10.1.2.3");
    }

    @Test
    void registerEndpointReturnsTokenPair() throws Exception {
        when(authService.register("a@b.test", null, "secret-123", "Ada"))
                .thenReturn(tokens("user", 5L, null));

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.test\",\"password\":\"secret-123\",\"nickname\":\"Ada\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(5))
                .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"));
    }

    @Test
    void loginFailureMapsTo401() throws Exception {
        when(authService.login("a@b.test", "wrong"))
                .thenThrow(new BusinessException(ErrorCode.UNAUTHORIZED, "账号或密码错误"));

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"account\":\"a@b.test\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.code()))
                .andExpect(jsonPath("$.message").value("账号或密码错误"));
    }

    @Test
    void meWithoutTokenReturns401() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.code()));
    }

    @Test
    void meReturnsCurrentIdentity() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "user"));
        when(authService.me(any(AuthPrincipal.class)))
                .thenReturn(new AuthService.MeView("user", 9L, null, "a@b.test", null, "Ada", List.of()));

        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(9))
                .andExpect(jsonPath("$.data.email").value("a@b.test"));
    }

    @Test
    void deactivateRequiresAccountNotGuest() throws Exception {
        AuthContext.set(new AuthPrincipal(null, "device-fp-1234567890", "guest"));
        mvc.perform(post("/api/v1/auth/deactivate"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("需要登录账号"));
    }

    @Test
    void deactivateDisablesCurrentUser() throws Exception {
        AuthContext.set(new AuthPrincipal(9L, null, "user"));

        mvc.perform(post("/api/v1/auth/deactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(authService).deactivate(9L);
    }
}
