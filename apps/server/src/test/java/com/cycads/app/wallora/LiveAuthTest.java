package com.cycads.app.wallora;

import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AuthService;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 真实库冒烟：Flyway V2（users.password_hash）已应用，注册 → 登录 → 刷新 → 当前身份 → 注销全链路
 * 与游客设备登记均落到 PostgreSQL。
 *
 * <p>默认跳过：{@code WALLORA_LIVE=true mvn -pl apps/server test -Dtest=LiveAuthTest}
 */
@SpringBootTest(properties = "wallora.ingest.schedule.enabled=false")
@EnabledIfEnvironmentVariable(named = "WALLORA_LIVE", matches = "true")
class LiveAuthTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void registerLoginRefreshDeactivateRoundTripAndGuestDevice() {
        Integer passwordColumn = jdbc.queryForObject(
                "select count(*) from information_schema.columns where table_name = 'users' and column_name = 'password_hash'",
                Integer.class);
        assertThat(passwordColumn).isEqualTo(1);

        String email = "live-" + System.currentTimeMillis() + "@example.test";
        AuthService.AuthTokens registered = authService.register(email, null, "live-secret-123", null);
        assertThat(registered.userId()).isNotNull();
        assertThat(registered.refreshToken()).isNotBlank();

        String storedHash = jdbc.queryForObject(
                "select password_hash from users where id = ?", String.class, registered.userId());
        assertThat(storedHash).startsWith("$2").doesNotContain("live-secret-123");
        assertThat(registered.accessToken()).doesNotContain("live-secret-123");

        AuthService.AuthTokens loggedIn = authService.login(email, "live-secret-123");
        assertThat(loggedIn.userId()).isEqualTo(registered.userId());

        AuthService.AuthTokens refreshed = authService.refresh(loggedIn.refreshToken());
        assertThat(refreshed.accessToken()).isNotBlank();

        AuthService.MeView me = authService.me(new AuthPrincipal(loggedIn.userId(), null, "user"));
        assertThat(me.email()).isEqualTo(email);
        assertThat(me.role()).isEqualTo("user");

        authService.deactivate(loggedIn.userId());
        assertThatThrownBy(() -> authService.login(email, "live-secret-123"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> authService.refresh(refreshed.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));

        String deviceFp = "live-device-" + System.nanoTime();
        deviceFp = deviceFp.substring(0, Math.min(deviceFp.length(), 40));
        AuthService.AuthTokens guest = authService.guest(deviceFp, "127.0.0.1");
        assertThat(guest.role()).isEqualTo("guest");
        Integer devices = jdbc.queryForObject(
                "select count(*) from devices where device_fp = ?", Integer.class, deviceFp);
        assertThat(devices).isEqualTo(1);
    }
}
