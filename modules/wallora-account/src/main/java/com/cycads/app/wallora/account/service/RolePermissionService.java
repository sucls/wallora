package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.domain.Role;
import com.cycads.app.wallora.account.query.RoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 角色权限解析服务：按角色编码读取权限点集合，供接口权限拦截器与 {@code /auth/me} 使用。
 *
 * <p>角色与权限表体量很小，直接查库不缓存，角色权限修改后立即对所有请求生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RolePermissionService {

    private final RoleRepository roleRepository;

    @Transactional(readOnly = true)
    public Set<String> permissionsForRole(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return Set.of();
        }
        Set<String> permissions = roleRepository.findById(roleCode.trim())
                .map(role -> Set.copyOf(role.getPermissions()))
                .orElse(Set.of());
        if (log.isTraceEnabled()) {
            log.trace("解析角色权限: role={} 权限数={}", roleCode, permissions.size());
        }
        return permissions;
    }

    /** 按权限目录顺序返回角色权限（用于 /auth/me 与角色列表展示）。 */
    @Transactional(readOnly = true)
    public List<String> orderedPermissions(String roleCode) {
        return ordered(permissionsForRole(roleCode));
    }

    public static List<String> ordered(Set<String> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (PermissionCatalog.Def def : PermissionCatalog.all()) {
            if (permissions.contains(def.key())) {
                ordered.add(def.key());
            }
        }
        for (String permission : permissions) {
            ordered.add(permission);
        }
        return List.copyOf(ordered);
    }

    public boolean hasPermission(String roleCode, String permission) {
        return permission != null && permissionsForRole(roleCode).contains(permission);
    }

    /** 内置角色编码常量引用，避免散落的魔法字符串。 */
    public static boolean isBuiltInAdmin(String roleCode) {
        return Role.ROLE_ADMIN.equals(roleCode);
    }
}
