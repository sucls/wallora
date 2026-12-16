-- 角色与权限（RBAC）：角色表 + 角色权限点表。
-- 内置 admin / user 两类角色（built_in=true，删除与权限不可改），运营可创建自定义角色并按权限点授权；
-- 权限点目录由后端代码 PermissionCatalog 定义，接口通过 @RequirePermission 注解 + 拦截器按角色权限裁决。

create table if not exists roles (
    code        varchar(32) primary key,
    name        varchar(64) not null,
    description varchar(255) not null default '',
    built_in    boolean     not null default false,
    sort        integer     not null default 0,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create table if not exists role_permissions (
    role_code  varchar(32) not null references roles (code) on delete cascade,
    permission varchar(64) not null,
    primary key (role_code, permission)
);

insert into roles (code, name, description, built_in, sort) values
    ('admin', '管理员', '内置角色：拥有全部管理端权限（不可删除，权限不可修改）', true, 0),
    ('user', '普通用户', '内置角色：C 端浏览、收藏与下载，不可进入管理端', true, 1)
on conflict (code) do nothing;

-- 内置管理员拥有全部权限点；普通用户不授予任何管理端权限
insert into role_permissions (role_code, permission) values
    ('admin', 'dashboard:view'),
    ('admin', 'images:read'),
    ('admin', 'images:write'),
    ('admin', 'images:batch'),
    ('admin', 'categories:manage'),
    ('admin', 'tags:manage'),
    ('admin', 'title-lexicon:manage'),
    ('admin', 'sources:manage'),
    ('admin', 'ingest:read'),
    ('admin', 'ingest:run'),
    ('admin', 'users:manage'),
    ('admin', 'roles:manage'),
    ('admin', 'storage:manage')
on conflict (role_code, permission) do nothing;
