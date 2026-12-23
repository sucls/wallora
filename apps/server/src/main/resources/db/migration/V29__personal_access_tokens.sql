-- V29: 个人访问凭证（Personal Access Token）。用于 Chrome 图片采集扩展、APK 发布脚本等长期/按用途访问。
-- 只存凭证的 SHA-256 哈希与前缀（用于列表展示），明文仅在生成时返回一次；权限范围复用管理端权限点。

create table if not exists sys_access_tokens (
    id           bigserial    primary key,
    user_id      bigint       not null references sys_users (id) on delete cascade,
    name         varchar(80)  not null,
    token_prefix varchar(24)  not null,
    token_hash   char(64)     not null unique,
    scopes       jsonb        not null default '[]'::jsonb,
    expires_at   timestamptz,
    last_used_at timestamptz,
    revoked_at   timestamptz,
    created_at   timestamptz  not null default now()
);

create index if not exists idx_access_tokens_user on sys_access_tokens (user_id);
