-- 入库校验组件配置（ingest_check_configs）：库内行覆盖组件默认值
--（默认值见代码 IngestCheck 定义 / yml wallora.ingest.*）。未配置的组件不落行、走默认。
create table if not exists ingest_check_configs (
    check_key  varchar(64) primary key,
    enabled    boolean     not null,
    params     jsonb       not null default '{}'::jsonb,
    updated_at timestamptz not null default now()
);

-- 新增权限点同步授予内置管理员角色（其余角色由运营在角色管理中自行勾选）
insert into role_permissions (role_code, permission) values
    ('admin', 'ingest:checks-manage')
on conflict (role_code, permission) do nothing;
