package com.cycads.app.wallora.account.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 管理端接口权限点声明：多个权限点为「任一满足」（any-of）。
 *
 * <p>由接入层权限拦截器读取；{@code /api/admin/**} 下未声明的接口默认拒绝（403），
 * 避免新增接口遗漏授权。当前登录角色权限来自 {@code sys_role_permissions}。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    /** 允许访问的权限点（任一命中即放行）；方法上的声明优先于类上的声明。 */
    String[] value();
}
