package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.AccessToken;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.error.AccountException;
import com.cycads.app.wallora.account.query.AccessTokenRepository;
import com.cycads.app.wallora.account.query.UserRepository;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.common.error.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccessTokenServiceTest {

    private AccessTokenRepository tokenRepository;
    private UserRepository userRepository;
    private RolePermissionService rolePermissionService;
    private AccessTokenService service;
    private User admin;
    private final AtomicLong idSeq = new AtomicLong(1);

    @BeforeEach
    void setUp() {
        tokenRepository = mock(AccessTokenRepository.class);
        userRepository = mock(UserRepository.class);
        rolePermissionService = mock(RolePermissionService.class);
        service = new AccessTokenService(tokenRepository, userRepository, rolePermissionService);
        admin = User.admin("admin@example.test", "hash", "Admin");
        ReflectionTestUtils.setField(admin, "id", 1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(rolePermissionService.permissionsForRole("admin"))
                .thenReturn(Set.of("ingest:run", "releases:manage", "users:manage"));
        when(tokenRepository.save(any(AccessToken.class))).thenAnswer(inv -> {
            AccessToken token = inv.getArgument(0);
            if (token.getId() == null) {
                ReflectionTestUtils.setField(token, "id", idSeq.getAndIncrement());
            }
            return token;
        });
    }

    @Test
    void createGeneratesPlainTokenOnceAndStoresOnlyHashAndPrefix() {
        AccessTokenService.CreatedToken created = service.create(
                1L, "  Chrome 扩展推送 ", List.of("ingest:run", "releases:manage", "ingest:run"), 30);

        String plain = created.plainToken();
        assertThat(plain).startsWith(AccessTokenService.TOKEN_PREFIX);
        assertThat(plain).hasSize(AccessTokenService.TOKEN_PREFIX.length() + 43);
        assertThat(created.token().name()).isEqualTo("Chrome 扩展推送");
        assertThat(created.token().scopes()).containsExactly("ingest:run", "releases:manage");
        assertThat(created.token().status()).isEqualTo("active");
        assertThat(created.token().expiresAt()).isAfter(OffsetDateTime.now().plusDays(29));
        assertThat(created.token().expiresAt()).isBefore(OffsetDateTime.now().plusDays(31));

        ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
        verify(tokenRepository).save(captor.capture());
        AccessToken saved = captor.getValue();
        assertThat(saved.getTokenHash()).isEqualTo(AccessTokenService.sha256Hex(plain));
        assertThat(saved.getTokenHash()).hasSize(64);
        assertThat(saved.getTokenHash()).doesNotContain(plain);
        assertThat(saved.getTokenPrefix())
                .startsWith("wlr_pat_")
                .contains("…")
                .doesNotContain(plain);
        assertThat(created.token().tokenPrefix()).isEqualTo(saved.getTokenPrefix());
        assertThat(saved.getScopes()).containsExactly("ingest:run", "releases:manage");
    }

    @Test
    void zeroExpiryDaysMeansNeverExpires() {
        AccessTokenService.CreatedToken created = service.create(1L, "永不过期", List.of("ingest:run"), 0);

        assertThat(created.token().expiresAt()).isNull();
    }

    @Test
    void rejectsUnknownOrUnownedScopesAndEmptyScopes() {
        assertThatThrownBy(() -> service.create(1L, "T", List.of("not:exists"), 30))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未知权限范围");
        when(rolePermissionService.permissionsForRole("admin")).thenReturn(Set.of("ingest:run"));
        assertThatThrownBy(() -> service.create(1L, "T", List.of("releases:manage"), 30))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("无权授予");
        assertThatThrownBy(() -> service.create(1L, "T", List.of(), 30))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少选择一个权限范围");
        assertThatThrownBy(() -> service.create(1L, "", List.of("ingest:run"), 30))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("备注");
        assertThatThrownBy(() -> service.create(1L, "T", List.of("ingest:run"), -1))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("有效期");
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void authenticateIntersectsScopesWithCurrentRolePermissions() {
        String plain = "wlr_pat_testtoken";
        AccessToken token = AccessToken.create(1L, "扩展", "wlr_pat_test…oken",
                AccessTokenService.sha256Hex(plain),
                List.of("ingest:run", "releases:manage", "users:manage"), null);
        ReflectionTestUtils.setField(token, "id", 9L);
        when(tokenRepository.findByTokenHash(AccessTokenService.sha256Hex(plain))).thenReturn(Optional.of(token));
        when(rolePermissionService.permissionsForRole("admin"))
                .thenReturn(Set.of("ingest:run", "releases:manage"));

        Optional<AuthPrincipal> principal = service.authenticate(plain);

        assertThat(principal).isPresent();
        AuthPrincipal p = principal.get();
        assertThat(p.userId()).isEqualTo(1L);
        assertThat(p.role()).isEqualTo("admin");
        assertThat(p.tokenId()).isEqualTo(9L);
        assertThat(p.isPersonalAccessToken()).isTrue();
        assertThat(p.scopes()).containsExactlyInAnyOrder("ingest:run", "releases:manage");
        assertThat(p.allowsPermission("ingest:run")).isTrue();
        assertThat(p.allowsPermission("users:manage")).isFalse();
        assertThat(token.getLastUsedAt()).isNotNull();
        verify(tokenRepository).save(token);
    }

    @Test
    void authenticateRejectsUnknownRevokedExpiredDisabledAndNonPatTokens() {
        when(tokenRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertThat(service.authenticate("wlr_pat_unknown")).isEmpty();
        assertThat(service.authenticate("eyJ.not.pat")).isEmpty();
        assertThat(service.authenticate(null)).isEmpty();

        String plain = "wlr_pat_revoked";
        AccessToken revoked = AccessToken.create(1L, "R", "wlr_pat_rev…oked",
                AccessTokenService.sha256Hex(plain), List.of("ingest:run"), null);
        revoked.revoke(OffsetDateTime.now());
        when(tokenRepository.findByTokenHash(AccessTokenService.sha256Hex(plain))).thenReturn(Optional.of(revoked));
        assertThat(service.authenticate(plain)).isEmpty();

        String expiredPlain = "wlr_pat_expired";
        AccessToken expired = AccessToken.create(1L, "E", "wlr_pat_exp…ired",
                AccessTokenService.sha256Hex(expiredPlain), List.of("ingest:run"),
                OffsetDateTime.now().minusMinutes(1));
        when(tokenRepository.findByTokenHash(AccessTokenService.sha256Hex(expiredPlain)))
                .thenReturn(Optional.of(expired));
        assertThat(service.authenticate(expiredPlain)).isEmpty();

        String disabledPlain = "wlr_pat_disabled";
        AccessToken active = AccessToken.create(1L, "D", "wlr_pat_dis…bled",
                AccessTokenService.sha256Hex(disabledPlain), List.of("ingest:run"), null);
        when(tokenRepository.findByTokenHash(AccessTokenService.sha256Hex(disabledPlain)))
                .thenReturn(Optional.of(active));
        admin.disable();
        assertThat(service.authenticate(disabledPlain)).isEmpty();
    }

    @Test
    void revokeOnlyAffectsOwnTokenAndIsIdempotent() {
        AccessToken token = AccessToken.create(1L, "扩展", "wlr_pat_test…oken", "a".repeat(64),
                List.of("ingest:run"), null);
        ReflectionTestUtils.setField(token, "id", 5L);
        when(tokenRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(token));

        service.revoke(1L, 5L);
        service.revoke(1L, 5L);

        assertThat(token.isRevoked()).isTrue();
        verify(tokenRepository).save(token);

        when(tokenRepository.findByIdAndUserId(6L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.revoke(1L, 6L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode().httpStatus()).isEqualTo(404));
    }

    @Test
    void listDerivesStatusAndAvailableScopesFollowsRolePermissions() {
        String plainExpired = "expired";
        AccessToken active = AccessToken.create(1L, "A", "p1", "h1", List.of("ingest:run"), null);
        AccessToken expired = AccessToken.create(1L, "B", "p2", "h2", List.of("ingest:run"),
                OffsetDateTime.now().minusDays(1));
        AccessToken revoked = AccessToken.create(1L, "C", "p3", "h3", List.of("ingest:run"), null);
        revoked.revoke(OffsetDateTime.now());
        when(tokenRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(active, expired, revoked));

        List<AccessTokenService.TokenView> views = service.list(1L);

        assertThat(views).extracting(AccessTokenService.TokenView::status)
                .containsExactly("active", "expired", "revoked");

        when(rolePermissionService.permissionsForRole("admin")).thenReturn(Set.of("releases:manage", "ingest:run"));
        assertThat(service.availableScopes(1L)).extracting(PermissionCatalog.Def::key)
                .containsExactly("ingest:run", "releases:manage");
        assertThat(plainExpired).isNotEmpty();
    }
}
