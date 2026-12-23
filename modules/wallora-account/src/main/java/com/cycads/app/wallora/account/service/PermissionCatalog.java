package com.cycads.app.wallora.account.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 管理端权限点目录（代码内置）：权限点用于 {@code @RequirePermission} 接口守卫与角色授权勾选。
 *
 * <p>新增管理接口时，在此登记权限点并给控制器加注解；前端角色管理页通过接口动态读取目录。
 */
public final class PermissionCatalog {

    /** 权限点定义。 */
    public record Def(String key, String group, String label, String description) {
    }

    private static final List<Def> DEFS = List.of(
            new Def("dashboard:view", "工作台", "查看工作台", "查看图源、采集与分类概览"),
            new Def("images:read", "图片库", "查看与检索", "查看图片列表、详情与随机命名建议"),
            new Def("images:write", "图片库", "编辑图片", "修改标题/分类/可见性/状态操作/标签"),
            new Def("images:batch", "图片库", "批量操作", "按勾选或按图源批量修改可见性、状态、分类与标签"),
            new Def("categories:manage", "内容运营", "分类管理", "新增与修改类目、二级分类及检索关键词"),
            new Def("tags:manage", "内容运营", "标签管理", "维护标签词表（新增/编辑/删除）"),
            new Def("title-lexicon:manage", "内容运营", "命名词库", "维护命名主题、词条、别名与预览取名"),
            new Def("home:manage", "内容运营", "首屏精选", "配置门户首页首屏右侧展示的 3 张精选图片"),
            new Def("sources:manage", "采集任务", "图源管理", "新增/修改/启停声明式图源配置"),
            new Def("ingest:checks-manage", "采集任务", "校验组件", "配置入库校验组件的启停与参数"),
            new Def("ingest:read", "采集任务", "查看采集任务", "查看采集任务、执行日志与条目明细"),
            new Def("ingest:run", "采集任务", "发起采集", "创建/执行采集任务，手工触发采集批次"),
            new Def("users:manage", "系统管理", "用户管理", "查看账号、修改昵称、角色与启用状态"),
            new Def("roles:manage", "系统管理", "角色管理", "维护自定义角色与权限点分配"),
            new Def("storage:manage", "系统管理", "存储管理", "编辑 S3 配置、探测、同步与切换存储模式"),
            new Def("releases:manage", "系统管理", "应用发布", "上传 APK 版本、发布 / 下线 / 回滚与强制更新设置")
    );

    private static final Set<String> KEYS;

    static {
        Set<String> keys = new LinkedHashSet<>();
        for (Def def : DEFS) {
            keys.add(def.key());
        }
        KEYS = Set.copyOf(keys);
    }

    private PermissionCatalog() {
    }

    public static List<Def> all() {
        return DEFS;
    }

    public static Set<String> keys() {
        return KEYS;
    }

    public static boolean isValid(String key) {
        return key != null && KEYS.contains(key.trim());
    }
}
