package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.Device;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.query.DeviceRepository;
import com.cycads.app.wallora.account.query.UserRepository;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final AuthProperties PROPS =
            new AuthProperties("test-secret-0123456789abcdef", 3600, 86400, 7200, "wallora", null, null);
    private static final String DEVICE_FP = "device-fp-1234567890";

    private UserRepository userRepository;
    private DeviceRepository deviceRepository;
    private TokenService tokenService;
    private RolePermissionService rolePermissionService;
    private AuthService authService;
    private final PasswordService passwordService = new PasswordService();
    private final BCryptPasswordEncoder legacyBcrypt = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        deviceRepository = mock(DeviceRepository.class);
        tokenService = new TokenService(PROPS);
        rolePermissionService = mock(RolePermissionService.class);
        authService = new AuthService(userRepository, deviceRepository, tokenService, PROPS, passwordService, rolePermissionService);
    }

    private User activeUser(Long id, String role, String rawPassword) {
        User user = "admin".equals(role)
                ? User.admin("ada@example.test", passwordService.encode(rawPassword), "Ada")
                : User.register("ada@example.test", null, passwordService.encode(rawPassword), "Ada");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    @Test
    void guestRegistersDeviceAndIssuesAnonymousToken() {
        when(deviceRepository.findByDeviceFp(DEVICE_FP)).thenReturn(Optional.empty());
        when(deviceRepository.save(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthService.AuthTokens tokens = authService.guest("  " + DEVICE_FP + " ", "203.0.113.9");

        assertThat(tokens.role()).isEqualTo("guest");
        assertThat(tokens.accessToken()).isNotBlank();
        assertThat(tokens.refreshToken()).isNull();
        assertThat(tokens.userId()).isNull();
        assertThat(tokens.deviceFp()).isEqualTo(DEVICE_FP);
        assertThat(tokens.expiresIn()).isEqualTo(7200L);
        assertThat(tokenService.parse(tokens.accessToken(), TokenService.TYPE_ACCESS).deviceFp()).isEqualTo(DEVICE_FP);
        verify(deviceRepository).save(argThat(device -> DEVICE_FP.equals(device.getDeviceFp())
                && "203.0.113.9".equals(device.getLastIp())
                && device.getLastActiveAt() != null));
    }

    @Test
    void guestRejectsMalformedDeviceFingerprint() {
        assertThatThrownBy(() -> authService.guest("short", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("deviceFp");
        verify(deviceRepository, never()).save(any());
    }

    @Test
    void registerCreatesHashedUserAndReturnsTokenPair() {
        when(userRepository.findByEmail("new@example.test")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User user = inv.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 5L);
            return user;
        });

        AuthService.AuthTokens tokens = authService.register(" New@Example.test ", null, "secret-123", null);

        assertThat(tokens.userId()).isEqualTo(5L);
        assertThat(tokens.role()).isEqualTo("user");
        assertThat(tokens.accessToken()).isNotBlank();
        assertThat(tokens.refreshToken()).isNotBlank();
        assertThat(tokenService.parse(tokens.refreshToken(), TokenService.TYPE_REFRESH).userId()).isEqualTo(5L);
        verify(userRepository).save(argThat(user ->
                "new@example.test".equals(user.getEmail())
                        && "new".equals(user.getNickname())
                        && user.getPasswordHash() != null
                        && !user.getPasswordHash().contains("secret-123")
                        && user.getPasswordHash().startsWith("$argon2id$")));
    }

    @Test
    void registerValidatesInputAndUniqueness() {
        assertBad(() -> authService.register(null, " ", "secret-123", null), "至少填写一个");
        assertBad(() -> authService.register("a@b.test", null, "short", null), "密码长度");
        assertBad(() -> authService.register("not-an-email", null, "secret-123", null), "邮箱格式");
        assertBad(() -> authService.register(null, "12345", "secret-123", null), "手机号格式");

        when(userRepository.findByEmail("taken@example.test")).thenReturn(Optional.of(activeUser(1L, "user", "secret-123")));
        assertBad(() -> authService.register("taken@example.test", null, "secret-123", null), "邮箱已注册");

        when(userRepository.findByPhone("13800138000")).thenReturn(Optional.of(activeUser(1L, "user", "secret-123")));
        assertBad(() -> authService.register(null, "13800138000", "secret-123", null), "手机号已注册");
        verify(userRepository, never()).save(any());
    }

    @Test
    void loginByEmailAndPhoneReturnsTokens() {
        User user = activeUser(9L, "user", "secret-123");
        when(userRepository.findByEmail("ada@example.test")).thenReturn(Optional.of(user));
        when(userRepository.findByPhone("13900139000")).thenReturn(Optional.of(user));

        AuthService.AuthTokens byEmail = authService.login("ADA@example.test", "secret-123");
        AuthService.AuthTokens byPhone = authService.login("13900139000", "secret-123");

        assertThat(byEmail.userId()).isEqualTo(9L);
        assertThat(byPhone.userId()).isEqualTo(9L);
        assertThat(byEmail.refreshToken()).isNotBlank();
    }

    @Test
    void legacyBcryptPasswordStillLogsInAndIsUpgradedToArgon2id() {
        User legacy = User.register("legacy@example.test", null, legacyBcrypt.encode("secret-123"), "Legacy");
        ReflectionTestUtils.setField(legacy, "id", 12L);
        when(userRepository.findByEmail("legacy@example.test")).thenReturn(Optional.of(legacy));
        assertThat(legacy.getPasswordHash()).startsWith("$2");

        AuthService.AuthTokens tokens = authService.login("legacy@example.test", "secret-123");

        assertThat(tokens.userId()).isEqualTo(12L);
        assertThat(legacy.getPasswordHash()).startsWith("$argon2id$");
        assertThat(passwordService.matches("secret-123", legacy.getPasswordHash())).isTrue();
        verify(userRepository).save(legacy);
    }

    @Test
    void loginFailsUniformlyForUnknownWrongPasswordOrDisabled() {
        User active = activeUser(9L, "user", "secret-123");
        User disabled = activeUser(10L, "user", "secret-123");
        disabled.disable();
        when(userRepository.findByEmail("ada@example.test")).thenReturn(Optional.of(active));
        when(userRepository.findByEmail("off@example.test")).thenReturn(Optional.of(disabled));
        when(userRepository.findByEmail("none@example.test")).thenReturn(Optional.empty());

        assertUnauthorized(() -> authService.login("ada@example.test", "wrong-password"), "账号或密码错误");
        assertUnauthorized(() -> authService.login("off@example.test", "secret-123"), "账号或密码错误");
        assertUnauthorized(() -> authService.login("none@example.test", "secret-123"), "账号或密码错误");
        assertUnauthorized(() -> authService.login(" ", "secret-123"), "账号或密码错误");
    }

    @Test
    void refreshRotatesTokensAndRejectsDisabledAccountOrWrongTokenType() {
        User active = activeUser(9L, "user", "secret-123");
        User disabled = activeUser(10L, "user", "secret-123");
        disabled.disable();
        when(userRepository.findById(9L)).thenReturn(Optional.of(active));
        when(userRepository.findById(10L)).thenReturn(Optional.of(disabled));
        String refresh = tokenService.issueRefreshToken(9L, "user");
        String disabledRefresh = tokenService.issueRefreshToken(10L, "user");
        String access = tokenService.issueAccessToken(new AuthPrincipal(9L, null, "user"));

        AuthService.AuthTokens rotated = authService.refresh(refresh);
        assertThat(rotated.userId()).isEqualTo(9L);
        assertThat(rotated.accessToken()).isNotBlank();
        assertThat(rotated.refreshToken()).isNotBlank();

        assertUnauthorized(() -> authService.refresh(disabledRefresh), "账号不可用");
        assertUnauthorized(() -> authService.refresh(access), "刷新令牌无效或已过期");
        assertUnauthorized(() -> authService.refresh("garbage"), "刷新令牌无效或已过期");
    }

    @Test
    void meDescribesUserOrGuestAndRejectsUnavailableAccount() {
        User user = activeUser(9L, "user", "secret-123");
        when(userRepository.findById(9L)).thenReturn(Optional.of(user));

        AuthService.MeView userView = authService.me(new AuthPrincipal(9L, null, "user"));
        assertThat(userView.email()).isEqualTo("ada@example.test");
        assertThat(userView.role()).isEqualTo("user");
        assertThat(userView.userId()).isEqualTo(9L);

        AuthService.MeView guestView = authService.me(new AuthPrincipal(null, DEVICE_FP, "guest"));
        assertThat(guestView.deviceFp()).isEqualTo(DEVICE_FP);
        assertThat(guestView.userId()).isNull();

        assertUnauthorized(() -> authService.me(new AuthPrincipal(404L, null, "user")), "账号不可用");
        assertUnauthorized(() -> authService.me(null), null);
    }

    @Test
    void deactivateDisablesAccount() {
        User user = activeUser(9L, "user", "secret-123");
        when(userRepository.findById(9L)).thenReturn(Optional.of(user));

        authService.deactivate(9L);

        assertThat(user.isActive()).isFalse();
        verify(userRepository).save(user);
        assertThatThrownBy(() -> authService.deactivate(404L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    private static void assertBad(ThrowableAssert.ThrowingCallable call, String message) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining(message);
    }

    private static void assertUnauthorized(ThrowableAssert.ThrowingCallable call, String message) {
        var assertion = assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        if (message != null) {
            assertion.hasMessageContaining(message);
        }
    }
}
