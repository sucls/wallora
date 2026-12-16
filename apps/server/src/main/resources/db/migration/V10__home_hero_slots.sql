-- 首页主视觉（门户首页首屏右侧 3 张图）人工配置，管理端「首页主视觉」维护。
-- 未配置任何行时，公开接口自动回退为最新上架的 3 张公开图片；配置不足 3 张时其余槽位也由最新上架补齐。
create table if not exists home_hero_slots (
    image_id   bigint primary key references images (id) on delete cascade,
    sort_order integer     not null,
    created_at timestamptz not null default now()
);

-- 新增权限点同步授予内置管理员角色（其余角色由运营在角色管理中自行勾选）
insert into role_permissions (role_code, permission) values
    ('admin', 'home:manage')
on conflict (role_code, permission) do nothing;
