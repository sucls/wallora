-- V26: 应用发布后台化。APK 版本与发布记录入库，nginx 退回纯反向代理，不再托管静态更新目录。
-- 同一 platform + channel 下最多一条 PUBLISHED 记录（由部分唯一索引保证），历史版本保留用于回滚。
-- 兼容路径 /wallora-update/latest.json 与 /wallora-update/wallora-android.apk 由后端直接提供，旧版 App 无需改动。

create table if not exists sys_app_releases (
    id                bigserial primary key,
    platform          varchar(16)  not null default 'android',
    channel           varchar(32)  not null default 'default',
    version_name      varchar(32)  not null,
    version_code      bigint       not null,
    apk_key           varchar(255) not null,
    size              bigint       not null,
    sha256            varchar(64)  not null,
    notes             text         not null default '',
    force_update      boolean      not null default false,
    min_version_code  bigint       not null default 0,
    status            varchar(16)  not null default 'ARCHIVED',
    published_at      timestamptz,
    created_at        timestamptz  not null default now(),
    constraint uq_app_releases_version unique (platform, channel, version_code)
);

create unique index if not exists uq_app_releases_published
    on sys_app_releases (platform, channel)
    where status = 'PUBLISHED';

insert into sys_role_permissions (role_code, permission) values
    ('admin', 'releases:manage')
on conflict (role_code, permission) do nothing;
