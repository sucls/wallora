package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");
    private static final AuthProperties PROPS =
            new AuthProperties("test-secret-0123456789abcdef", 3600, 86400, 7200, "wallora", null, null);

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final TokenService tokens = new TokenService(PROPS, clock);

    @Test
    void issuesAndParsesUserAccessToken() {
        String token = tokens.issueAccessToken(new AuthPrincipal(7L, null, "user"));

        TokenService.TokenClaims claims = tokens.parse(token, TokenService.TYPE_ACCESS);

        assertThat(claims.userId()).isEqualTo(7L);
        assertThat(claims.deviceFp()).isNull();
        assertThat(claims.role()).isEqualTo("user");
        assertThat(claims.type()).isEqualTo(TokenService.TYPE_ACCESS);
        assertThat(claims.expiresAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(claims.toPrincipal()).isEqualTo(new AuthPrincipal(7L, null, "user"));
    }

    @Test
    void issuesGuestTokenWithGuestTtl() {
        String token = tokens.issueAccessToken(new AuthPrincipal(null, "device-fp-1234567890", "guest"));

        TokenService.TokenClaims claims = tokens.parse(token, TokenService.TYPE_ACCESS);

        assertThat(claims.userId()).isNull();
        assertThat(claims.deviceFp()).isEqualTo("device-fp-1234567890");
        assertThat(claims.role()).isEqualTo("guest");
        assertThat(claims.expiresAt()).isEqualTo(NOW.plusSeconds(7200));
    }

    @Test
    void refreshTokenIsNotAcceptedAsAccessToken() {
        String refresh = tokens.issueRefreshToken(7L, "user");

        assertThatThrownBy(() -> tokens.parse(refresh, TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("类型不匹配");
        assertThat(tokens.parse(refresh, TokenService.TYPE_REFRESH).userId()).isEqualTo(7L);
    }

    @Test
    void rejectsTamperedSignatureAndPayload() {
        String token = tokens.issueAccessToken(new AuthPrincipal(7L, null, "user"));
        String[] parts = token.split("\\.");
        String tamperedSignature = parts[0] + "." + parts[1] + "." + parts[2].substring(0, parts[2].length() - 1)
                + (parts[2].endsWith("A") ? "B" : "A");

        assertThatThrownBy(() -> tokens.parse(tamperedSignature, TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class);
        assertThatThrownBy(() -> tokens.parse("not-a-jwt", TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class);
        assertThatThrownBy(() -> tokens.parse("", TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsTokenSignedWithAnotherSecretOrIssuer() {
        String token = tokens.issueAccessToken(new AuthPrincipal(7L, null, "user"));
        TokenService otherSecret = new TokenService(
                new AuthProperties("another-secret-0123456789abcdef", 3600, 86400, 7200, "wallora", null, null), clock);
        TokenService otherIssuer = new TokenService(
                new AuthProperties("test-secret-0123456789abcdef", 3600, 86400, 7200, "other-issuer", null, null), clock);

        assertThatThrownBy(() -> otherSecret.parse(token, TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class);
        assertThatThrownBy(() -> otherIssuer.parse(token, TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("签发方");
    }

    @Test
    void rejectsExpiredToken() {
        String token = tokens.issueAccessToken(new AuthPrincipal(7L, null, "user"));
        TokenService later = new TokenService(PROPS, Clock.fixed(NOW.plus(Duration.ofSeconds(3600)), ZoneOffset.UTC));

        assertThatThrownBy(() -> later.parse(token, TokenService.TYPE_ACCESS))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("过期");
    }
}
