package com.cycads.app.wallora.account.domain;

import com.cycads.app.wallora.account.error.AccountException;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 角色（roles）。{@code code} 与 {@code users.role}、JWT 角色声明一致。
 *
 * <p>内置 {@code admin} / {@code user} 不可删除、权限不可修改；自定义角色可按权限点授权，
 * 权限点集合存于 {@code sys_role_permissions}，合法性由服务层对照权限目录校验。
 */
@Entity
@Table(name = "sys_roles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role {

    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_USER = "user";
    private static final Pattern CODE_PATTERN = Pattern.compile("[a-z][a-z0-9_-]{1,31}");
    private static final int MAX_NAME = 64;
    private static final int MAX_DESCRIPTION = 255;

    /** 角色编码（主键，小写字母开头，2–32 位）。 */
    @Id
    @Column(length = 32)
    private String code;

    /** 角色名称。 */
    @Column(nullable = false, length = 64)
    private String name;

    /** 角色说明。 */
    @Column(nullable = false, length = 255)
    private String description = "";

    /** 是否内置角色（内置角色不可删除、权限不可改）。 */
    @Column(name = "built_in", nullable = false)
    private boolean builtIn;

    /** 展示排序（越小越靠前）。 */
    @Column(nullable = false)
    private int sort;

    /** 权限点集合（如 images:read / storage:manage）。 */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sys_role_permissions", joinColumns = @JoinColumn(name = "role_code"))
    @Column(name = "permission", nullable = false, length = 64)
    private Set<String> permissions = new LinkedHashSet<>();

    public static Role create(String code, String name, String description, Set<String> permissions, int sort) {
        Role role = new Role();
        role.code = normalizeCode(code);
        role.name = validateName(name);
        role.description = validateDescription(description);
        role.builtIn = false;
        role.sort = Math.max(0, sort);
        role.permissions = copyPermissions(permissions);
        return role;
    }

    /** 修改名称与说明（内置与自定义角色都可用）。 */
    public void updateDetails(String name, String description) {
        this.name = validateName(name);
        this.description = validateDescription(description);
    }

    /** 替换权限点（仅自定义角色调用；内置角色由服务层拒绝）。 */
    public void replacePermissions(Set<String> permissions) {
        this.permissions.clear();
        this.permissions.addAll(copyPermissions(permissions));
    }

    public static String normalizeCode(String code) {
        String value = code == null ? "" : code.trim().toLowerCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(value).matches()) {
            throw AccountException.illegalArgument("角色编码需为 2–32 位小写字母/数字/连字符/下划线，且以字母开头: " + code);
        }
        return value;
    }

    private static String validateName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw AccountException.illegalArgument("角色名称不可为空");
        }
        if (value.length() > MAX_NAME) {
            throw AccountException.illegalArgument("角色名称不能超过 " + MAX_NAME + " 个字符");
        }
        return value;
    }

    private static String validateDescription(String description) {
        String value = description == null ? "" : description.trim();
        if (value.length() > MAX_DESCRIPTION) {
            throw AccountException.illegalArgument("角色说明不能超过 " + MAX_DESCRIPTION + " 个字符");
        }
        return value;
    }

    private static Set<String> copyPermissions(Set<String> permissions) {
        Set<String> copy = new LinkedHashSet<>();
        if (permissions != null) {
            for (String permission : permissions) {
                if (permission != null && !permission.isBlank()) {
                    copy.add(permission.trim());
                }
            }
        }
        return copy;
    }
}
