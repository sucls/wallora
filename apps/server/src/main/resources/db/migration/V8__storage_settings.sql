-- 存储配置（在线可改，管理端「存储管理」维护）：单行表 id=1。
-- 字段为空表示未覆盖，运行时回落到 application.yml / 环境变量（WALLORA_STORAGE_* / WALLORA_S3_*）；
-- 管理端保存后写覆盖值并即时重建存储实现，切换 provider 无需重启。
create table if not exists storage_settings (
    id            smallint primary key,
    provider      varchar(16),
    s3_endpoint   varchar(512),
    s3_region     varchar(64),
    s3_bucket     varchar(128),
    s3_access_key varchar(128),
    s3_secret_key varchar(512),
    s3_path_style boolean,
    updated_at    timestamptz not null default now()
);

insert into storage_settings (id) values (1) on conflict (id) do nothing;
