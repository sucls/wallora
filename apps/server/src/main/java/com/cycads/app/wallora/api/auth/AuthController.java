package com.cycads.app.wallora.api.auth;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.service.AuthService;
import com.cycads.app.wallora.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账号与认证接口：游客登记、注册、登录、刷新令牌、当前身份、注销。
 *
 * <p>令牌通过 {@code Authorization: Bearer <accessToken>} 携带；管理端接口另需 admin 角色（由
 * {@code JwtAuthFilter} 在 {@code /api/admin/**} 上强制）。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    public record GuestRequest(String deviceFp) {
    }

    public record RegisterRequest(String email, String phone, String password, String nickname) {
    }

    public record LoginRequest(String account, String password) {
    }

    public record RefreshRequest(String refreshToken) {
    }

    @PostMapping("/guest")
    public ApiResponse<AuthService.AuthTokens> guest(@RequestBody GuestRequest request,
                                                    HttpServletRequest http) {
        return ApiResponse.ok(authService.guest(request.deviceFp(), http.getRemoteAddr()));
    }

    @PostMapping("/register")
    public ApiResponse<AuthService.AuthTokens> register(@RequestBody RegisterRequest request) {
        return ApiResponse.ok(authService.register(
                request.email(), request.phone(), request.password(), request.nickname()));
    }

    @PostMapping("/login")
    public ApiResponse<AuthService.AuthTokens> login(@RequestBody LoginRequest request) {
        return ApiResponse.ok(authService.login(request.account(), request.password()));
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthService.AuthTokens> refresh(@RequestBody RefreshRequest request) {
        return ApiResponse.ok(authService.refresh(request.refreshToken()));
    }

    @GetMapping("/me")
    public ApiResponse<AuthService.MeView> me() {
        return ApiResponse.ok(authService.me(AuthContext.require()));
    }

    @PostMapping("/deactivate")
    public ApiResponse<Void> deactivate() {
        authService.deactivate(AuthContext.requireUserId());
        return ApiResponse.ok(null);
    }
}
