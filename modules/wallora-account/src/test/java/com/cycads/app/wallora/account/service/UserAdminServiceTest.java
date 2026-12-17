package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.Role;
import com.cycads.app.wallora.account.domain.User;
import com.cycads.app.wallora.account.query.RoleRepository;
import com.cycads.app.wallora.account.query.UserRepository;
import com.cycads.app.wallora.common.error.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserAdminServiceTest {

    private UserRepository userRepository;
    private RoleRepository roleRepository;
    private PasswordService passwordService;
    private UserAdminService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        roleRepository = mock(RoleRepository.class);
        passwordService = mock(PasswordService.class);
        service = new UserAdminService(userRepository, roleRepository, passwordService);
    }

    private static User user(long id, String email, String role, String nickname) {
        User user;
        if ("admin".equals(role)) {
            user = User.admin(email, "hash", nickname);
        } else if ("user".equals(role)) {
            user = User.register(email, null, "hash", nickname);
        } else {
            user = User.register(email, null, "hash", nickname);
            user.changeRole(role);
        }
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private static Role role(String code, String name, boolean builtIn, String... permissions) {
        Role role = Role.create(code, name, "", new LinkedHashSet<>(List.of(permissions)), 0);
        if (builtIn) {
            ReflectionTestUtils.setField(role, "builtIn", true);
        }
        return role;
    }

    private void stubBuiltInRoles() {
        when(roleRepository.findAllByOrderBySortAscCodeAsc()).thenReturn(List.of(
                role("admin", "管理员", true, "dashboard:view", "users:manage"),
                role("user", "普通用户", true)));
    }

    @Test
    void listFiltersByKeywordRoleAndStatus() {
        stubBuiltInRoles();
        User admin = user(1L, "admin@example.test", "admin", "管理员");
        User alice = user(2L, "alice@example.test", "user", "爱丽丝");
        User bob = user(3L, "bob@example.test", "user", "鲍勃");
        bob.disable();
        when(userRepository.findAll(any(org.springframework.data.domain.Sort.class)))
                .thenReturn(List.of(admin, alice, bob));

        assertThat(service.list("example", null, null)).hasSize(3);
        assertThat(service.list("alice", null, null)).extracting(UserAdminService.AdminUserView::id)
                .containsExactly(2L);
        assertThat(service.list(null, "user", "disabled")).extracting(UserAdminService.AdminUserView::id)
                .containsExactly(3L);
        assertThat(service.list(null, null, null).get(0).roleName()).isEqualTo("管理员");
    }

    @Test
    void updateRejectsSelfRoleOrStatusButAllowsNickname() {
        stubBuiltInRoles();
        User admin = user(1L, "admin@example.test", "admin", "管理员");
        when(roleRepository.existsById("user")).thenReturn(true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.update(1L, 1L, "user", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能修改当前登录账号");
        verify(userRepository, never()).save(any());

        UserAdminService.AdminUserView renamed = service.update(1L, 1L, null, null, "新管理员");
        assertThat(renamed.nickname()).isEqualTo("新管理员");
        assertThat(admin.getNickname()).isEqualTo("新管理员");
    }

    @Test
    void updateProtectsLastActiveAdmin() {
        User admin = user(1L, "admin@example.test", "admin", "管理员");
        when(roleRepository.existsById("user")).thenReturn(true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.countByRoleAndStatus("admin", "active")).thenReturn(1L);

        assertThatThrownBy(() -> service.update(1L, 9L, "user", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少保留一个启用的管理员");
        assertThatThrownBy(() -> service.update(1L, 9L, null, "disabled"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少保留一个启用的管理员");
    }

    @Test
    void updateChangesRoleStatusAndNicknameWithExistingRole() {
        stubBuiltInRoles();
        User alice = user(2L, "alice@example.test", "user", "爱丽丝");
        when(roleRepository.existsById("admin")).thenReturn(true);
        when(roleRepository.existsById("reviewer")).thenReturn(true);
        when(userRepository.findById(2L)).thenReturn(Optional.of(alice));
        when(userRepository.save(alice)).thenReturn(alice);

        UserAdminService.AdminUserView promoted = service.update(2L, 1L, "admin", null, null);
        assertThat(promoted.role()).isEqualTo("admin");
        assertThat(alice.isAdmin()).isTrue();

        when(userRepository.countByRoleAndStatus("admin", "active")).thenReturn(2L);
        UserAdminService.AdminUserView reviewed = service.update(2L, 1L, "reviewer", "disabled", "审核员");
        assertThat(reviewed.role()).isEqualTo("reviewer");
        assertThat(reviewed.status()).isEqualTo("disabled");
        assertThat(reviewed.nickname()).isEqualTo("审核员");

        UserAdminService.AdminUserView enabled = service.update(2L, 1L, null, "active", null);
        assertThat(enabled.status()).isEqualTo("active");
        assertThat(alice.isActive()).isTrue();
    }

    @Test
    void updateValidatesRoleExistsStatusAndNickname() {
        User alice = user(2L, "alice@example.test", "user", "爱丽丝");
        when(userRepository.findById(2L)).thenReturn(Optional.of(alice));
        when(userRepository.findById(99L)).thenReturn(Optional.empty());
        when(roleRepository.existsById("root")).thenReturn(false);

        assertThatThrownBy(() -> service.update(2L, 1L, "root", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("角色不存在");
        assertThatThrownBy(() -> service.update(2L, 1L, null, "frozen"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("状态仅支持");
        assertThatThrownBy(() -> service.update(2L, 1L, null, null, "  "))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("昵称不可为空");
        assertThatThrownBy(() -> service.update(99L, 1L, null, "disabled"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户不存在");
    }

    @Test
    void rolesExposePermissionsAndActiveCounts() {
        stubBuiltInRoles();
        when(userRepository.countByRoleAndStatus("admin", "active")).thenReturn(2L);
        when(userRepository.countByRoleAndStatus("admin", "disabled")).thenReturn(1L);
        when(userRepository.countByRoleAndStatus("user", "active")).thenReturn(5L);
        when(userRepository.countByRoleAndStatus("user", "disabled")).thenReturn(2L);

        List<UserAdminService.RoleView> roles = service.roles();

        assertThat(roles).hasSize(2);
        assertThat(roles.get(0).code()).isEqualTo("admin");
        assertThat(roles.get(0).builtIn()).isTrue();
        assertThat(roles.get(0).userCount()).isEqualTo(3L);
        assertThat(roles.get(0).activeCount()).isEqualTo(2L);
        assertThat(roles.get(0).permissions()).contains("dashboard:view", "users:manage");
        assertThat(roles.get(1).code()).isEqualTo("user");
        assertThat(roles.get(1).userCount()).isEqualTo(7L);
        assertThat(roles.get(1).permissions()).isEmpty();
    }

    @Test
    void createsUpdatesAndDeletesCustomRolesWithPermissionValidation() {
        when(roleRepository.existsById("reviewer")).thenReturn(false);
        when(roleRepository.save(any(Role.class))).thenAnswer(inv -> inv.getArgument(0));

        UserAdminService.RoleView created = service.createRole(new UserAdminService.RoleCommand(
                "reviewer", "审核员", "只负责审核", List.of("images:read", "images:write")));
        assertThat(created.code()).isEqualTo("reviewer");
        assertThat(created.builtIn()).isFalse();
        assertThat(created.permissions()).containsExactly("images:read", "images:write");

        assertThatThrownBy(() -> service.createRole(new UserAdminService.RoleCommand(
                "bad-role", "坏权限", "", List.of("unknown:perm"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未知权限点");

        Role stored = role("reviewer", "审核员", false, "images:read");
        when(roleRepository.findById("reviewer")).thenReturn(Optional.of(stored));
        UserAdminService.RoleView updated = service.updateRole("reviewer",
                new UserAdminService.RoleCommand(null, "审核专员", "调整权限", List.of("images:read", "ingest:read")));
        assertThat(updated.name()).isEqualTo("审核专员");
        assertThat(updated.permissions()).containsExactly("images:read", "ingest:read");

        Role builtInAdmin = role("admin", "管理员", true, "dashboard:view");
        when(roleRepository.findById("admin")).thenReturn(Optional.of(builtInAdmin));
        assertThatThrownBy(() -> service.updateRole("admin",
                new UserAdminService.RoleCommand(null, "管理员", "", List.of("dashboard:view", "images:read"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("内置角色的权限不可修改");

        when(userRepository.countByRole("reviewer")).thenReturn(2L);
        assertThatThrownBy(() -> service.deleteRole("reviewer"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仍有 2 个账号");
        when(userRepository.countByRole("reviewer")).thenReturn(0L);
        service.deleteRole("reviewer");
        verify(roleRepository).delete(stored);

        when(roleRepository.findById("admin")).thenReturn(Optional.of(builtInAdmin));
        assertThatThrownBy(() -> service.deleteRole("admin"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("内置角色不可删除");
    }

    @Test
    void permissionCatalogIsValidatedAndOrdered() {
        assertThat(PermissionCatalog.all()).extracting(PermissionCatalog.Def::key)
                .contains("dashboard:view", "storage:manage", "roles:manage");
        assertThat(PermissionCatalog.isValid("images:read")).isTrue();
        assertThat(PermissionCatalog.isValid("nope")).isFalse();
        Set<String> input = new LinkedHashSet<>(List.of("z", "storage:manage", "images:read"));
        assertThat(RolePermissionService.ordered(input)).containsExactly("images:read", "storage:manage", "z");
    }

    @Test
    void createAddsUserWithEncodedPasswordAndDefaultNickname() {
        stubBuiltInRoles();
        when(roleRepository.existsById("user")).thenReturn(true);
        when(userRepository.findByEmail("new@example.test")).thenReturn(Optional.empty());
        when(passwordService.encode("secret-123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });

        UserAdminService.AdminUserView created = service.create(new UserAdminService.UserCreateCommand(
                "New@Example.test", null, "secret-123", null, null));

        assertThat(created.id()).isEqualTo(42L);
        assertThat(created.email()).isEqualTo("new@example.test");
        assertThat(created.nickname()).isEqualTo("new");
        assertThat(created.role()).isEqualTo("user");
        assertThat(created.roleName()).isEqualTo("普通用户");
        assertThat(created.status()).isEqualTo("active");
        verify(passwordService).encode("secret-123");
    }

    @Test
    void createWithPhoneAndCustomRole() {
        stubBuiltInRoles();
        when(roleRepository.existsById("editor")).thenReturn(true);
        when(userRepository.findByPhone("13800000000")).thenReturn(Optional.empty());
        when(passwordService.encode("secret-123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 43L);
            return saved;
        });

        UserAdminService.AdminUserView created = service.create(new UserAdminService.UserCreateCommand(
                null, "13800000000", "secret-123", "小编", "editor"));

        assertThat(created.phone()).isEqualTo("13800000000");
        assertThat(created.role()).isEqualTo("editor");
        assertThat(created.nickname()).isEqualTo("小编");
    }

    @Test
    void createValidatesIdentityPasswordRoleAndDuplicates() {
        stubBuiltInRoles();
        when(roleRepository.existsById("ghost")).thenReturn(false);
        when(userRepository.findByEmail("dup@example.test"))
                .thenReturn(Optional.of(user(1L, "dup@example.test", "user", "已存在")));

        assertThatThrownBy(() -> service.create(new UserAdminService.UserCreateCommand(
                null, null, "secret-123", null, "user"))).hasMessageContaining("至少填写一个");
        assertThatThrownBy(() -> service.create(new UserAdminService.UserCreateCommand(
                "ok@example.test", null, "short", null, "user"))).hasMessageContaining("密码长度");
        assertThatThrownBy(() -> service.create(new UserAdminService.UserCreateCommand(
                "bad-email", null, "secret-123", null, "user"))).hasMessageContaining("邮箱格式");
        assertThatThrownBy(() -> service.create(new UserAdminService.UserCreateCommand(
                "dup@example.test", null, "secret-123", null, "user"))).hasMessageContaining("邮箱已注册");
        assertThatThrownBy(() -> service.create(new UserAdminService.UserCreateCommand(
                "ok@example.test", null, "secret-123", null, "ghost"))).hasMessageContaining("角色不存在");
        verify(userRepository, never()).save(any(User.class));
    }
}
