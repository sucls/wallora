package com.cycads.app.wallora;

import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.service.AuthService;
import com.cycads.app.wallora.account.service.TokenService;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 真实库冒烟：Flyway V2（users.password_hash）已应用，注册 → 登录 → 刷新 → 当前身份 → 注销全链路
 * 与游客设备登记均落到 PostgreSQL。
 *
 * <p>默认跳过：{@code WALLORA_LIVE=true mvn -pl apps/server test -Dtest=LiveAuthTest}
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "wallora.ingest.schedule.enabled=false")
@EnabledIfEnvironmentVariable(named = "WALLORA_LIVE", matches = "true")
class LiveAuthTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @LocalServerPort
    private int port;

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
                "select password_hash from sys_users where id = ?", String.class, registered.userId());
        assertThat(storedHash).startsWith("$argon2id$").doesNotContain("live-secret-123");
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
                "select count(*) from sys_devices where device_fp = ?", Integer.class, deviceFp);
        assertThat(devices).isEqualTo(1);
    }

    @Test
    void springSecurityEnforcesAdminEndpointsAndLegacyBcryptUpgradesOnLogin() throws Exception {
        HttpClient client = HttpClient.newHttpClient();

        HttpResponse<String> anonymous = get(client, "/api/admin/categories", null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(anonymous.body()).contains("\"code\":40100");

        String email = "sec-" + System.nanoTime() + "@example.test";
        AuthService.AuthTokens user = authService.register(email, null, "live-secret-123", null);
        HttpResponse<String> forbidden = get(client, "/api/admin/categories", user.accessToken());
        assertThat(forbidden.statusCode()).isEqualTo(403);
        assertThat(forbidden.body()).contains("\"code\":40300");

        String adminToken = tokenService.issueAccessToken(new AuthPrincipal(1L, null, "admin"));
        HttpResponse<String> allowed = get(client, "/api/admin/categories", adminToken);
        assertThat(allowed.statusCode()).isEqualTo(200);
        assertThat(allowed.body()).contains("\"code\":0");

        assertThat(get(client, "/api/v1/categories", null).statusCode()).isEqualTo(200);

        // 存量 BCrypt 哈希仍可登录，并在登录成功后自动升级为 Argon2id
        String legacyEmail = "legacy-" + System.nanoTime() + "@example.test";
        AuthService.AuthTokens created = authService.register(legacyEmail, null, "legacy-pass-123", null);
        jdbc.update("update sys_users set password_hash = ? where id = ?",
                new BCryptPasswordEncoder().encode("legacy-pass-123"), created.userId());
        AuthService.AuthTokens loggedIn = authService.login(legacyEmail, "legacy-pass-123");
        assertThat(loggedIn.userId()).isEqualTo(created.userId());
        String upgraded = jdbc.queryForObject(
                "select password_hash from sys_users where id = ?", String.class, created.userId());
        assertThat(upgraded).startsWith("$argon2id$");
    }

    private HttpResponse<String> get(HttpClient client, String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(java.time.Duration.ofSeconds(10))
                .GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
