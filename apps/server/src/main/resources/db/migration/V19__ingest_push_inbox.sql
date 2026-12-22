-- V19（ADR-009）：Push 通道收件箱（Chrome 扩展等客户端推送的图片先入队，由 PushAdapter 消费）
create table if not exists ingest_push_inbox (
    id            bigserial primary key,
    external_id   varchar(128) not null unique,          -- bytes 模式 = SHA-256(内容)；URL 模式 = SHA-256(pageUrl+originalUrl)
    status        varchar(16)  not null default 'pending', -- pending | processed
    original_url  varchar(1024),
    content_type  varchar(64),
    staged_key    varchar(255),                           -- bytes 模式暂存对象 key；处理后删除
    payload       jsonb        not null default '{}'::jsonb,
    last_error    varchar(500),
    created_at    timestamptz  not null default now(),
    updated_at    timestamptz  not null default now()
);

create index if not exists idx_ingest_push_inbox_status on ingest_push_inbox (status, id);
