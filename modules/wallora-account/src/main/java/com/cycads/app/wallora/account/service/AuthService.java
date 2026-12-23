package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.error.AccountException;
import com.cycads.app.wallora.account.domain.AccountRules;
import com.cycads.app.wallora.account.domain.Device;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.query.DeviceRepository;
import com.cycads.app.wallora.account.query.UserRepository;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 账号与认证服务：游客设备登记、邮箱/手机号 + 密码注册登录、刷新令牌、当前身份、注销。
 *
 * <p>设计取舍：
 * <ul>
 *   <li>首版未接入短信/邮件通道：手机号与邮箱只做格式校验与唯一性约束，不做可达性验证；</li>
 *   <li>密码用 Argon2id 存储（标准 Spring Security Crypto + BouncyCastle）；存量 BCrypt 仍可登录，
 *       登录成功后自动升级为 Argon2id；登录失败统一返回「账号或密码错误」，不区分账号不存在/密码错误/已停用；</li>
 *   <li>无状态 JWT：不存会话表，注销后 refresh 立即失效、access 最迟于 TTL 过期失效。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String TOKEN_TYPE = "Bearer";

    /** 登录 / 注册 / 刷新成功后返回的令牌集合。游客没有 refreshToken。 */
    public record AuthTokens(
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresIn,
            String role,
            Long userId,
            String deviceFp
    ) {
    }

    /** 当前身份视图。 */
    public record MeView(
            String role,
            Long userId,
            String deviceFp,
            String email,
            String phone,
            String nickname,
            List<String> permissions
    ) {
    }

    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final TokenService tokenService;
    private final AuthProperties properties;
    private final PasswordService passwordService;
    private final RolePermissionService rolePermissionService;

    /** 游客登记/续期：设备指纹不存在则插入，存在则刷新活跃时间；返回匿名访问令牌。 */
    @Transactional
    public AuthTokens guest(String deviceFp, String ip) {
        String fp = deviceFp == null ? null : deviceFp.trim();
        if (!AccountRules.isDeviceFp(fp)) {
            throw bad("deviceFp 格式不合法（16–64 位字母、数字、下划线或短横线）");
        }
        log.trace("游客访问: deviceFp={} ip={}", fp, ip);
        OffsetDateTime now = OffsetDateTime.now();
        Device device = deviceRepository.findByDeviceFp(fp)
                .orElseGet(() -> Device.firstSeen(fp, ip, now));
        device.touch(ip, now);
        deviceRepository.save(device);

        AuthPrincipal principal = new AuthPrincipal(null, fp, AuthPrincipal.ROLE_GUEST);
        return new AuthTokens(tokenService.issueAccessToken(principal), null, TOKEN_TYPE,
                properties.guestTtlSeconds(), AuthPrincipal.ROLE_GUEST, null, fp);
    }

    /** 注册并直接登录。邮箱与手机号至少填一个。 */
    @Transactional
    public AuthTokens register(String rawEmail, String rawPhone, String password, String nickname) {
        String email = normalizeEmail(rawEmail);
        String phone = normalizePhone(rawPhone);
        if (email == null && phone == null) {
            throw bad("邮箱或手机号至少填写一个");
        }
        validatePassword(password);
        String nick = normalizeNickname(nickname, email, phone);
        if (email != null && userRepository.findByEmail(email).isPresent()) {
            throw bad("邮箱已注册");
        }
        if (phone != null && userRepository.findByPhone(phone).isPresent()) {
            throw bad("手机号已注册");
        }
        User saved = userRepository.save(
                User.register(email, phone, passwordService.encode(password), nick));
        log.info("新用户注册成功: userId={} 方式={}", saved.getId(), email != null ? "email" : "phone");
        return tokensFor(saved);
    }

    /** 账号（邮箱或手机号）+ 密码登录；存量 BCrypt 哈希在登录成功后自动升级为 Argon2id。 */
    @Transactional
    public AuthTokens login(String account, String password) {
        if (account == null || account.isBlank() || password == null || password.isEmpty()) {
            throw loginFailed();
        }
        String key = account.trim();
        Optional<User> found = key.contains("@")
                ? userRepository.findByEmail(key.toLowerCase(Locale.ROOT))
                : userRepository.findByPhone(key);
        User user = found.orElse(null);
        if (user == null || user.getPasswordHash() == null || !user.isActive()
                || !passwordService.matches(password, user.getPasswordHash())) {
            log.warn("登录失败: 账号类型={} 用户存在={} 状态可用={}",
                    key.contains("@") ? "email" : "phone", user != null, user != null && user.isActive());
            throw loginFailed();
        }
        if (passwordService.needsUpgrade(user.getPasswordHash())) {
            user.changePasswordHash(passwordService.encode(password));
            userRepository.save(user);
            log.info("密码哈希已升级为 Argon2id: userId={}", user.getId());
        }
        log.info("登录成功: userId={} role={}", user.getId(), user.getRole());
        return tokensFor(user);
    }

    /** 用 refresh token 换一对新令牌；账号已停用则拒绝。 */
    @Transactional(readOnly = true)
    public AuthTokens refresh(String refreshToken) {
        TokenService.TokenClaims claims;
        try {
            claims = tokenService.parse(refreshToken, TokenService.TYPE_REFRESH);
        } catch (InvalidTokenException e) {
            throw AccountException.unauthorized("刷新令牌无效或已过期");
        }
        if (claims.userId() == null) {
            throw AccountException.unauthorized("刷新令牌无效或已过期");
        }
        User user = userRepository.findById(claims.userId())
                .filter(User::isActive)
                .orElseThrow(() -> AccountException.unauthorized("账号不可用"));
        log.info("刷新令牌成功: userId={} role={}", user.getId(), user.getRole());
        return tokensFor(user);
    }

    /** 当前身份：登录用户查库返回资料，游客只返回设备指纹与角色。 */
    @Transactional(readOnly = true)
    public MeView me(AuthPrincipal principal) {
        if (log.isTraceEnabled()) {
            log.trace("读取当前身份: userId={} role={} deviceFp={}", principal == null ? null : principal.userId(),
                    principal == null ? null : principal.role(), principal == null ? null : principal.deviceFp());
        }
        if (principal == null) {
            throw AccountException.unauthorized();
        }
        if (principal.userId() != null) {
            User user = userRepository.findById(principal.userId())
                    .filter(User::isActive)
                    .orElseThrow(() -> AccountException.unauthorized("账号不可用"));
            List<String> permissions = rolePermissionService.orderedPermissions(user.getRole());
            if (principal.isScoped()) {
                permissions = permissions.stream()
                        .filter(principal::allowsPermission)
                        .toList();
            }
            return new MeView(user.getRole(), user.getId(), principal.deviceFp(),
                    user.getEmail(), user.getPhone(), user.getNickname(), permissions);
        }
        if (principal.deviceFp() != null) {
            return new MeView(principal.role(), null, principal.deviceFp(), null, null, null, List.of());
        }
        throw AccountException.unauthorized();
    }

    /** 注销账号（软停用）：保留数据用于审计，refresh 立即失效。 */
    @Transactional
    public void deactivate(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> AccountException.notFound("账号不存在"));
        user.disable();
        userRepository.save(user);
        log.info("用户注销: userId={}", userId);
    }

    private AuthTokens tokensFor(User user) {
        AuthPrincipal principal = new AuthPrincipal(user.getId(), null, user.getRole());
        log.trace("签发令牌对: userId={} role={}", user.getId(), user.getRole());
        String access = tokenService.issueAccessToken(principal);
        String refresh = tokenService.issueRefreshToken(user.getId(), user.getRole());
        return new AuthTokens(access, refresh, TOKEN_TYPE, properties.accessTtlSeconds(),
                user.getRole(), user.getId(), null);
    }

    private static String normalizeEmail(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String email = raw.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 128 || !AccountRules.isEmail(email)) {
            throw bad("邮箱格式不正确");
        }
        return email;
    }

    private static String normalizePhone(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String phone = raw.trim();
        if (!AccountRules.isPhone(phone)) {
            throw bad("手机号格式不正确");
        }
        return phone;
    }

    private static void validatePassword(String password) {
        if (!AccountRules.isAcceptablePassword(password)) {
            throw bad("密码长度需在 " + AccountRules.PASSWORD_MIN + "–" + AccountRules.PASSWORD_MAX + " 位之间");
        }
    }

    private static String normalizeNickname(String raw, String email, String phone) {
        if (raw != null && !raw.isBlank()) {
            String nick = raw.trim();
            if (nick.length() > 64) {
                throw bad("昵称最长 64 个字符");
            }
            return nick;
        }
        if (email != null) {
            return email.substring(0, email.indexOf('@'));
        }
        return "用户" + phone.substring(phone.length() - 4);
    }

    private static BusinessException bad(String message) {
        return AccountException.badRequest(message);
    }

    private static BusinessException loginFailed() {
        return AccountException.unauthorized("账号或密码错误");
    }
}
