package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.error.AccountException;
import com.cycads.app.wallora.account.domain.AccountRules;
import com.cycads.app.wallora.account.domain.Role;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.query.RoleRepository;
import com.cycads.app.wallora.account.query.UserRepository;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 管理端用户与角色服务。
 *
 * <p>角色存于 {@code sys_roles} / {@code sys_role_permissions}：内置 {@code admin}（全部权限，不可删除、权限不可改）
 * 与 {@code user}（C 端，无管理端权限），可创建自定义角色并按权限点授权；用户通过 {@code users.role}
 * 关联角色编码。关键保护：管理员不能修改自己的角色/状态（可改昵称），系统始终至少保留一个启用的管理员。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAdminService {

    public static final String ROLE_ADMIN = Role.ROLE_ADMIN;
    public static final String ROLE_USER = Role.ROLE_USER;
    public static final String STATUS_ACTIVE = User.STATUS_ACTIVE;
    public static final String STATUS_DISABLED = User.STATUS_DISABLED;

    private static final int MAX_LIST = 500;
    private static final int MAX_NICKNAME = 64;

    /** 管理端用户视图（含角色名称，便于自定义角色展示）。 */
    public record AdminUserView(
            Long id, String email, String phone, String nickname,
            String role, String roleName, String status, OffsetDateTime createdAt) {
    }

    /** 角色定义与成员统计。 */
    public record RoleView(
            String code, String name, String description, boolean builtIn,
            List<String> permissions, long userCount, long activeCount) {
    }

    /** 角色创建/更新命令（code 仅创建时使用；permissions 为权限点 key 列表）。 */
    public record RoleCommand(String code, String name, String description, List<String> permissions) {
    }

    /** 管理端新增账号命令：邮箱/手机号至少一项，密码 8–64 位，角色默认 user。 */
    public record UserCreateCommand(String email, String phone, String password, String nickname, String role) {
    }

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordService passwordService;

    // ── 用户 ──────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AdminUserView> list(String keyword, String role, String status) {
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
        if (log.isTraceEnabled()) {
            log.trace("查询后台用户列表: hasKeyword={} role={} status={}", kw != null, role, status);
        }
        String roleFilter = blankToNull(role);
        String statusFilter = blankToNull(status);
        Map<String, String> roleNames = roleNames();
        return userRepository.findAll(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))
                .stream()
                .filter(u -> roleFilter == null || roleFilter.equals(u.getRole()))
                .filter(u -> statusFilter == null || statusFilter.equals(u.getStatus()))
                .filter(u -> kw == null || matches(u, kw))
                .limit(MAX_LIST)
                .map(u -> toView(u, roleNames))
                .toList();
    }

    /**
     * 管理端新增账号：校验账号格式与唯一性、密码长度与角色存在性，密码以 Argon2id 落库。
     * 创建后状态为 active，可直接登录。
     */
    @Transactional
    public AdminUserView create(UserCreateCommand command) {
        if (command == null) {
            throw bad("请求体不能为空");
        }
        String email = normalizeEmail(command.email());
        String phone = normalizePhone(command.phone());
        if (email == null && phone == null) {
            throw bad("邮箱或手机号至少填写一个");
        }
        if (!AccountRules.isAcceptablePassword(command.password())) {
            throw bad("密码长度需在 " + AccountRules.PASSWORD_MIN + "–" + AccountRules.PASSWORD_MAX + " 位之间");
        }
        if (email != null && userRepository.findByEmail(email).isPresent()) {
            throw bad("邮箱已注册");
        }
        if (phone != null && userRepository.findByPhone(phone).isPresent()) {
            throw bad("手机号已注册");
        }
        String requestedRole = blankToNull(command.role());
        String role = validateRole(requestedRole == null ? ROLE_USER : requestedRole);
        if (role == null) {
            role = ROLE_USER;
        }
        String nickname = normalizeNewNickname(command.nickname(), email, phone);
        User user = User.register(email, phone, passwordService.encode(command.password()), nickname);
        user.changeRole(role);
        User saved = userRepository.save(user);
        log.info("管理端新增账号: userId={} role={}", saved.getId(), saved.getRole());
        return toView(saved, roleNames());
    }

    /** 修改角色、启用状态与昵称（null 表示保持不变）；拒绝自锁与移除最后一个可用管理员。 */
    @Transactional
    public AdminUserView update(Long id, Long actorId, String role, String status, String nickname) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> AccountException.notFound("用户不存在: " + id));
        String nextRole = validateRole(role);
        String nextStatus = validateStatus(status);
        String nextNickname = validateNickname(nickname);
        boolean roleChanged = nextRole != null && !nextRole.equals(user.getRole());
        boolean statusChanged = nextStatus != null && !nextStatus.equals(user.getStatus());
        boolean nicknameChanged = nextNickname != null && !nextNickname.equals(user.getNickname());
        if (!roleChanged && !statusChanged && !nicknameChanged) {
            return toView(user, roleNames());
        }
        if (actorId != null && actorId.equals(user.getId()) && (roleChanged || statusChanged)) {
            throw bad("不能修改当前登录账号自己的角色或状态");
        }
        boolean losesActiveAdmin = user.isActive() && User.ROLE_ADMIN.equals(user.getRole())
                && ((roleChanged && !User.ROLE_ADMIN.equals(nextRole))
                || (statusChanged && User.STATUS_DISABLED.equals(nextStatus)));
        if (losesActiveAdmin && userRepository.countByRoleAndStatus(User.ROLE_ADMIN, User.STATUS_ACTIVE) <= 1) {
            throw bad("系统至少保留一个启用的管理员账号");
        }
        if (roleChanged) {
            user.changeRole(nextRole);
        }
        if (statusChanged) {
            if (User.STATUS_ACTIVE.equals(nextStatus)) {
                user.enable();
            } else {
                user.disable();
            }
        }
        if (nicknameChanged) {
            try {
                user.changeNickname(nextNickname);
            } catch (IllegalArgumentException | BusinessException e) {
                throw bad(e.getMessage());
            }
        }
        User saved = userRepository.save(user);
        log.info("管理端修改账号: userId={} actorId={} role={} status={} nicknameChanged={}",
                saved.getId(), actorId, saved.getRole(), saved.getStatus(), nicknameChanged);
        return toView(saved, roleNames());
    }

    /** 兼容旧调用（仅改角色/状态）。 */
    @Transactional
    public AdminUserView update(Long id, Long actorId, String role, String status) {
        return update(id, actorId, role, status, null);
    }

    // ── 角色 ──────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RoleView> roles() {
        return roleRepository.findAllByOrderBySortAscCodeAsc().stream()
                .map(this::toRoleView)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PermissionCatalog.Def> permissionCatalog() {
        return PermissionCatalog.all();
    }

    @Transactional
    public RoleView createRole(RoleCommand command) {
        String code;
        try {
            code = Role.normalizeCode(command.code());
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        if (roleRepository.existsById(code)) {
            throw bad("角色编码已存在: " + code);
        }
        Set<String> permissions = validatePermissions(command.permissions());
        Role role;
        try {
            role = Role.create(code, command.name(), command.description(), permissions, (int) roleRepository.count());
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        Role saved = roleRepository.save(role);
        log.info("管理端新增角色: code={} 权限数={}", saved.getCode(), saved.getPermissions().size());
        return toRoleView(saved);
    }

    @Transactional
    public RoleView updateRole(String code, RoleCommand command) {
        Role role = roleRepository.findById(code)
                .orElseThrow(() -> AccountException.notFound("角色不存在: " + code));
        Set<String> permissions = command.permissions() == null
                ? Set.copyOf(role.getPermissions()) : validatePermissions(command.permissions());
        if (role.isBuiltIn() && !permissions.equals(Set.copyOf(role.getPermissions()))) {
            throw bad("内置角色的权限不可修改: " + code);
        }
        try {
            role.updateDetails(command.name() == null ? role.getName() : command.name(), command.description());
            if (!role.isBuiltIn()) {
                role.replacePermissions(permissions);
            }
        } catch (IllegalArgumentException | BusinessException e) {
            throw bad(e.getMessage());
        }
        Role saved = roleRepository.save(role);
        log.info("管理端修改角色: code={} 权限数={}", saved.getCode(), saved.getPermissions().size());
        return toRoleView(saved);
    }

    @Transactional
    public void deleteRole(String code) {
        Role role = roleRepository.findById(code)
                .orElseThrow(() -> AccountException.notFound("角色不存在: " + code));
        if (role.isBuiltIn()) {
            throw bad("内置角色不可删除: " + code);
        }
        long users = userRepository.countByRole(code);
        if (users > 0) {
            throw bad("仍有 " + users + " 个账号使用该角色，请先调整这些账号的角色");
        }
        roleRepository.delete(role);
        log.info("管理端删除角色: code={}", code);
    }

    private RoleView toRoleView(Role role) {
        long active = userRepository.countByRoleAndStatus(role.getCode(), STATUS_ACTIVE);
        long disabled = userRepository.countByRoleAndStatus(role.getCode(), STATUS_DISABLED);
        return new RoleView(role.getCode(), role.getName(), role.getDescription(), role.isBuiltIn(),
                RolePermissionService.ordered(role.getPermissions()), active + disabled, active);
    }

    private Set<String> validatePermissions(List<String> permissions) {
        Set<String> result = new LinkedHashSet<>();
        if (permissions == null) {
            return result;
        }
        for (String permission : permissions) {
            String key = permission == null ? "" : permission.trim();
            if (!PermissionCatalog.isValid(key)) {
                throw bad("未知权限点: " + permission);
            }
            result.add(key);
        }
        return result;
    }

    private Map<String, String> roleNames() {
        Map<String, String> names = new LinkedHashMap<>();
        for (Role role : roleRepository.findAllByOrderBySortAscCodeAsc()) {
            names.put(role.getCode(), role.getName());
        }
        return names;
    }

    private static boolean matches(User user, String keyword) {
        return contains(user.getEmail(), keyword)
                || contains(user.getPhone(), keyword)
                || contains(user.getNickname(), keyword);
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }

    private String validateRole(String role) {
        String value = blankToNull(role);
        if (value == null) {
            return null;
        }
        String code = value.toLowerCase(Locale.ROOT);
        if (!roleRepository.existsById(code)) {
            throw bad("角色不存在: " + role);
        }
        return code;
    }

    private static String validateStatus(String status) {
        String value = blankToNull(status);
        if (value == null) {
            return null;
        }
        if (!STATUS_ACTIVE.equals(value) && !STATUS_DISABLED.equals(value)) {
            throw bad("状态仅支持 active / disabled: " + status);
        }
        return value;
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

    private static String normalizeNewNickname(String raw, String email, String phone) {
        if (raw != null && !raw.isBlank()) {
            String nick = raw.trim();
            if (nick.length() > MAX_NICKNAME) {
                throw bad("昵称最长 " + MAX_NICKNAME + " 个字符");
            }
            return nick;
        }
        if (email != null) {
            return email.substring(0, email.indexOf('@'));
        }
        return "用户" + phone.substring(phone.length() - 4);
    }

    private static String validateNickname(String nickname) {
        if (nickname == null) {
            return null;
        }
        String value = nickname.trim();
        if (value.isEmpty()) {
            throw bad("昵称不可为空");
        }
        if (value.length() > MAX_NICKNAME) {
            throw bad("昵称不能超过 " + MAX_NICKNAME + " 个字符");
        }
        return value;
    }

    private static AdminUserView toView(User user, Map<String, String> roleNames) {
        String roleName = roleNames.getOrDefault(user.getRole(), user.getRole());
        return new AdminUserView(user.getId(), user.getEmail(), user.getPhone(), user.getNickname(),
                user.getRole(), roleName, user.getStatus(), user.getCreatedAt());
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static BusinessException bad(String message) {
        return AccountException.badRequest(message);
    }
}
