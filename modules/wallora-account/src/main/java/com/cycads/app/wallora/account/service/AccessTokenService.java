package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.AccessToken;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.error.AccountException;
import com.cycads.app.wallora.account.query.AccessTokenRepository;
import com.cycads.app.wallora.account.query.UserRepository;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.common.error.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 个人访问凭证服务（GitHub Classic PAT 风格的简化实现）。
 *
 * <p>安全要点：
 * <ul>
 *   <li>明文格式 {@code wlr_pat_<43位Base64URL>}，只在创建响应中返回一次；库内仅保存 SHA-256 哈希与展示前缀；</li>
 *   <li>凭证权限范围必须非空且为创建人当前角色权限点的子集；认证时再与角色当前权限取交集，权限回收即时生效；</li>
 *   <li>吊销立即生效；过期或账号停用后认证失败。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessTokenService {

    public static final String TOKEN_PREFIX = "wlr_pat_";
    public static final int MAX_TOKENS_PER_USER = 50;
    public static final int MAX_NAME_LENGTH = 80;
    public static final int DEFAULT_EXPIRES_DAYS = 90;
    public static final int MAX_EXPIRES_DAYS = 3650;

    private static final String STATUS_ACTIVE = "active";
    private static final String STATUS_EXPIRED = "expired";
    private static final String STATUS_REVOKED = "revoked";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long TOUCH_INTERVAL_MINUTES = 1;

    public record TokenView(
            Long id,
            String name,
            String tokenPrefix,
            List<String> scopes,
            OffsetDateTime expiresAt,
            OffsetDateTime lastUsedAt,
            OffsetDateTime createdAt,
            OffsetDateTime revokedAt,
            String status
    ) {
    }

    public record CreatedToken(TokenView token, String plainToken) {
    }

    private final AccessTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final RolePermissionService rolePermissionService;

    @Transactional(readOnly = true)
    public List<TokenView> list(Long userId) {
        return tokenRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toView)
                .toList();
    }

    /** 当前账号可授予的权限范围（角色权限与权限目录的交集，按目录顺序）。 */
    @Transactional(readOnly = true)
    public List<PermissionCatalog.Def> availableScopes(Long userId) {
        User user = requireActiveUser(userId);
        Set<String> owned = rolePermissionService.permissionsForRole(user.getRole());
        return PermissionCatalog.all().stream()
                .filter(def -> owned.contains(def.key()))
                .toList();
    }

    @Transactional
    public CreatedToken create(Long userId, String rawName, List<String> rawScopes, Integer expiresInDays) {
        User user = requireActiveUser(userId);
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw bad("凭证备注必填且不超过 " + MAX_NAME_LENGTH + " 字符");
        }
        Set<String> owned = rolePermissionService.permissionsForRole(user.getRole());
        LinkedHashSet<String> granted = new LinkedHashSet<>();
        if (rawScopes != null) {
            for (String raw : rawScopes) {
                String key = raw == null ? "" : raw.trim();
                if (key.isEmpty()) {
                    continue;
                }
                if (!PermissionCatalog.isValid(key)) {
                    throw bad("未知权限范围: " + key);
                }
                if (!owned.contains(key)) {
                    throw bad("当前账号无权授予权限范围: " + key);
                }
                granted.add(key);
            }
        }
        if (granted.isEmpty()) {
            throw bad("至少选择一个权限范围");
        }
        List<String> scopes = RolePermissionService.ordered(granted);
        OffsetDateTime expiresAt = resolveExpiresAt(expiresInDays);
        if (tokenRepository.countActiveByUserId(userId, OffsetDateTime.now()) >= MAX_TOKENS_PER_USER) {
            throw bad("有效访问凭证数量已达上限（" + MAX_TOKENS_PER_USER + "），请先吊销不再使用的凭证");
        }
        String random = randomSecret();
        String plain = TOKEN_PREFIX + random;
        String prefix = TOKEN_PREFIX + random.substring(0, 6) + "…" + random.substring(random.length() - 4);
        AccessToken saved = tokenRepository.save(AccessToken.create(
                user.getId(), name, prefix, sha256Hex(plain), scopes, expiresAt));
        log.info("已生成访问凭证: tokenId={} userId={} name={} prefix={} scopes={} expiresAt={}",
                saved.getId(), user.getId(), name, prefix, scopes, expiresAt);
        return new CreatedToken(toView(saved), plain);
    }

    @Transactional
    public void revoke(Long userId, Long tokenId) {
        AccessToken token = tokenRepository.findByIdAndUserId(tokenId, userId)
                .orElseThrow(() -> AccountException.notFound("访问凭证不存在"));
        if (!token.isRevoked()) {
            token.revoke(OffsetDateTime.now());
            tokenRepository.save(token);
            log.info("已吊销访问凭证: tokenId={} userId={} prefix={}", token.getId(), userId, token.getTokenPrefix());
        }
    }

    /**
     * 校验访问凭证并构建请求主体；无效、过期、已吊销或账号停用返回 empty。
     * 有效权限 = 凭证 scopes ∩ 用户当前角色权限。
     */
    @Transactional
    public Optional<AuthPrincipal> authenticate(String plainToken) {
        if (plainToken == null || !plainToken.startsWith(TOKEN_PREFIX)) {
            return Optional.empty();
        }
        Optional<AccessToken> found = tokenRepository.findByTokenHash(sha256Hex(plainToken));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AccessToken token = found.get();
        OffsetDateTime now = OffsetDateTime.now();
        if (token.isRevoked() || token.isExpired(now)) {
            return Optional.empty();
        }
        Optional<User> user = userRepository.findById(token.getUserId()).filter(User::isActive);
        if (user.isEmpty()) {
            return Optional.empty();
        }
        Set<String> rolePermissions = rolePermissionService.permissionsForRole(user.get().getRole());
        LinkedHashSet<String> effective = new LinkedHashSet<>();
        for (String scope : token.getScopes()) {
            if (rolePermissions.contains(scope)) {
                effective.add(scope);
            }
        }
        if (token.getLastUsedAt() == null
                || token.getLastUsedAt().isBefore(now.minusMinutes(TOUCH_INTERVAL_MINUTES))) {
            token.touch(now);
            tokenRepository.save(token);
        }
        return Optional.of(new AuthPrincipal(
                user.get().getId(), null, user.get().getRole(), effective, token.getId()));
    }

    private OffsetDateTime resolveExpiresAt(Integer expiresInDays) {
        int days = expiresInDays == null ? DEFAULT_EXPIRES_DAYS : expiresInDays;
        if (days == 0) {
            return null;
        }
        if (days < 0 || days > MAX_EXPIRES_DAYS) {
            throw bad("有效期天数应在 1–" + MAX_EXPIRES_DAYS + " 之间，0 表示永不过期");
        }
        return OffsetDateTime.now().plusDays(days);
    }

    private TokenView toView(AccessToken token) {
        OffsetDateTime now = OffsetDateTime.now();
        String status;
        if (token.isRevoked()) {
            status = STATUS_REVOKED;
        } else if (token.isExpired(now)) {
            status = STATUS_EXPIRED;
        } else {
            status = STATUS_ACTIVE;
        }
        return new TokenView(
                token.getId(), token.getName(), token.getTokenPrefix(),
                List.copyOf(token.getScopes()),
                token.getExpiresAt(), token.getLastUsedAt(), token.getCreatedAt(), token.getRevokedAt(), status);
    }

    private User requireActiveUser(Long userId) {
        return userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> AccountException.unauthorized("账号不可用"));
    }

    private static String randomSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static BusinessException bad(String message) {
        return AccountException.badRequest(message);
    }
}
