package com.cycads.app.wallora.api.auth;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.account.service.PermissionCatalog;
import com.cycads.app.wallora.account.service.UserAdminService;
import com.cycads.app.wallora.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 用户与角色：用户列表/编辑（昵称/角色/状态）、角色 CRUD 与权限点目录。
 *
 * <p>保护规则在服务层：不能修改自己的角色或状态，至少保留一个启用的管理员；内置角色不可删除且权限不可改。
 * 管理端可直接新增账号（邮箱/手机号至少一项，密码 8–64 位，角色来自角色管理）。
 * 接口权限：用户接口需 {@code users:manage}；角色读取允许 {@code roles:manage} 或 {@code users:manage}，
 * 角色写操作与权限目录需 {@code roles:manage}。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserAdminService userAdminService;

    public record UserUpdateRequest(String role, String status, String nickname) {
    }

    public record UserCreateRequest(String email, String phone, String password, String nickname, String role) {
    }

    public record RoleUpsertRequest(String code, String name, String description, List<String> permissions) {
        UserAdminService.RoleCommand toCommand() {
            return new UserAdminService.RoleCommand(code, name, description, permissions);
        }
    }

    // ── 用户 ──────────────────────────────────────────────────────────────────

    @GetMapping("/users")
    @RequirePermission("users:manage")
    public ApiResponse<List<UserAdminService.AdminUserView>> users(@RequestParam(required = false) String q,
                                                                   @RequestParam(required = false) String role,
                                                                   @RequestParam(required = false) String status) {
        return ApiResponse.ok(userAdminService.list(q, role, status));
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("users:manage")
    public ApiResponse<UserAdminService.AdminUserView> createUser(@RequestBody UserCreateRequest request) {
        return ApiResponse.ok(userAdminService.create(new UserAdminService.UserCreateCommand(
                request.email(), request.phone(), request.password(), request.nickname(), request.role())));
    }

    @PatchMapping("/users/{id}")
    @RequirePermission("users:manage")
    public ApiResponse<UserAdminService.AdminUserView> updateUser(@PathVariable Long id,
                                                                  @RequestBody UserUpdateRequest request) {
        Long actorId = AuthContext.requireUserId();
        return ApiResponse.ok(userAdminService.update(
                id, actorId, request.role(), request.status(), request.nickname()));
    }

    // ── 角色与权限点 ──────────────────────────────────────────────────────────

    @GetMapping("/roles")
    @RequirePermission({"roles:manage", "users:manage"})
    public ApiResponse<List<UserAdminService.RoleView>> roles() {
        return ApiResponse.ok(userAdminService.roles());
    }

    @GetMapping("/permissions")
    @RequirePermission("roles:manage")
    public ApiResponse<List<PermissionCatalog.Def>> permissions() {
        return ApiResponse.ok(userAdminService.permissionCatalog());
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("roles:manage")
    public ApiResponse<UserAdminService.RoleView> createRole(@RequestBody RoleUpsertRequest request) {
        return ApiResponse.ok(userAdminService.createRole(request.toCommand()));
    }

    @PutMapping("/roles/{code}")
    @RequirePermission("roles:manage")
    public ApiResponse<UserAdminService.RoleView> updateRole(@PathVariable String code,
                                                             @RequestBody RoleUpsertRequest request) {
        return ApiResponse.ok(userAdminService.updateRole(code, request.toCommand()));
    }

    @DeleteMapping("/roles/{code}")
    @RequirePermission("roles:manage")
    public ApiResponse<Void> deleteRole(@PathVariable String code) {
        userAdminService.deleteRole(code);
        return ApiResponse.ok(null);
    }
}
