package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.query.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthSecurityAndBootstrapTest {

    private static AuthProperties props(String secret, String adminEmail, String adminPassword) {
        return new AuthProperties(secret, 3600, 86400, 7200, "wallora", adminEmail, adminPassword);
    }

    @Test
    void prodProfileRejectsDefaultOrShortSecret() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new AuthSecurityCheck(props("dev-only-change-me", null, null), prod)
                .afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthSecurityCheck(props("too-short-secret", null, null), prod)
                .afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
        new AuthSecurityCheck(props("a-very-long-random-secret-of-32-plus-bytes!!", null, null), prod)
                .afterPropertiesSet();
    }

    @Test
    void nonProdProfileAllowsDevSecret() {
        new AuthSecurityCheck(props("dev-only-change-me", null, null), new MockEnvironment()).afterPropertiesSet();
    }

    @Test
    void bootstrapCreatesAdminOnlyWhenEmailMissing() {
        UserRepository repo = mock(UserRepository.class);
        when(repo.findByEmail("admin@example.test")).thenReturn(Optional.empty());
        AdminBootstrap bootstrap = new AdminBootstrap(repo,
                props("secret-0123456789abcdef", "Admin@Example.test", "admin-pass-123"), new PasswordService());

        bootstrap.run(new DefaultApplicationArguments());

        verify(repo).save(argThat(user -> user.isAdmin() && user.isActive()
                && "admin@example.test".equals(user.getEmail())
                && user.getPasswordHash() != null
                && user.getPasswordHash().startsWith("$argon2id$")
                && !user.getPasswordHash().contains("admin-pass-123")));
    }

    @Test
    void bootstrapDoesNotPromoteExistingOrdinaryUser() {
        UserRepository repo = mock(UserRepository.class);
        User ordinary = User.register("admin@example.test", null, "hash", "someone");
        ReflectionTestUtils.setField(ordinary, "id", 1L);
        when(repo.findByEmail("admin@example.test")).thenReturn(Optional.of(ordinary));
        AdminBootstrap bootstrap = new AdminBootstrap(repo,
                props("secret-0123456789abcdef", "admin@example.test", "admin-pass-123"), new PasswordService());

        bootstrap.run(new DefaultApplicationArguments());

        verify(repo, never()).save(any());
    }

    @Test
    void bootstrapSkipsWhenNotConfiguredAndFailsOnBadConfig() {
        UserRepository repo = mock(UserRepository.class);
        PasswordService passwords = new PasswordService();
        new AdminBootstrap(repo, props("secret-0123456789abcdef", null, null), passwords)
                .run(new DefaultApplicationArguments());
        verify(repo, never()).save(any());

        assertThatThrownBy(() -> new AdminBootstrap(repo, props("secret-0123456789abcdef", "bad-email", "admin-pass-123"), passwords)
                .run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("邮箱格式");
        assertThatThrownBy(() -> new AdminBootstrap(repo, props("secret-0123456789abcdef", "admin@example.test", "short"), passwords)
                .run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("密码长度");
    }
}
