-- Wallora 核心表结构（方案第六章）
-- 约束：所有许可相关字段必须在入库时写入，不可后补；数据库只存 object key，不存 URL。

create table users (
    id            bigserial primary key,
    phone         varchar(32) unique,
    email         varchar(128) unique,
    nickname      varchar(64),
    avatar_key    varchar(255),
    role          varchar(16)  not null default 'user',
    status        varchar(16)  not null default 'active',
    created_at    timestamptz  not null default now()
);

-- 游客识别与防刷：device_fp 由客户端生成，服务端校验并绑定
create table devices (
    id             bigserial primary key,
    device_fp      varchar(64) not null unique,
    user_id        bigint references users (id),
    last_ip        varchar(64),
    last_active_at timestamptz
);

create table sources (
    id           bigserial primary key,
    name         varchar(64)  not null unique,
    adapter_type varchar(16)  not null,          -- api|site|upload|directory|generate
    adapter_bean varchar(128) not null,
    enabled      boolean      not null default true,
    config       jsonb        not null default '{}'::jsonb,
    last_sync_at timestamptz
);

create table ingest_batches (
    id           bigserial primary key,
    source_id    bigint      not null references sources (id),
    trigger      varchar(16) not null,           -- schedule|manual|upload|rescan
    params       jsonb       not null default '{}'::jsonb,
    started_at   timestamptz not null default now(),
    finished_at  timestamptz,
    n_discovered int         not null default 0,
    n_fetched    int         not null default 0,
    n_published  int         not null default 0,
    n_skipped    int         not null default 0,
    n_failed     int         not null default 0
);

-- 逐条状态机：断点续跑的权威依据
create table ingest_items (
    id          bigserial primary key,
    batch_id    bigint      not null references ingest_batches (id),
    source_id   bigint      not null references sources (id),
    external_id varchar(128) not null,
    stage       varchar(24) not null,            -- 见 IngestStage
    status      varchar(16) not null default 'running',
    attempts    int         not null default 0,
    last_error  text,
    raw_key     varchar(255),                    -- 原始响应留档，供规则变更后重放
    normalized  jsonb,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (source_id, external_id)
);

create table categories (
    id        bigserial primary key,
    parent_id bigint references categories (id),
    name      varchar(64) not null,
    slug      varchar(64) not null unique,
    sort      int         not null default 0,
    status    varchar(16) not null default 'active'
);

create table images (
    id              bigserial primary key,
    title           varchar(200) not null,
    author          varchar(120),                -- 作者/机构：attribution_required 时客户端必须展示
    author_url      varchar(512),
    category_id     bigint references categories (id),
    media_type      varchar(16)  not null default 'image',
    width           int          not null,
    height          int          not null,
    ratio           numeric(6, 4) not null,      -- height / width
    dominant_color  varchar(16),
    license         varchar(64),                 -- 仅展示用
    license_url     varchar(255),
    rights_flags    jsonb        not null,       -- 判断一律用它，见方案 6.1
    source          varchar(64)  not null,
    external_id     varchar(128) not null,
    source_page     varchar(512),
    fetched_at      timestamptz  not null,
    provenance      jsonb,                       -- 生成型：model/prompt/seed/attempt_count
    original_key    varchar(255) not null,
    status          varchar(16)  not null default 'pending_review',
    visibility      varchar(16)  not null default 'public',   -- public|private：private 永不对外展示
    quality_score   numeric(4, 2),
    reviewed_at     timestamptz,                 -- 审核时间
    reviewed_by     bigint references users (id),
    reject_reason   varchar(255),
    created_at      timestamptz  not null default now(),
    unique (source, external_id),
    constraint ck_images_visibility check (visibility in ('public', 'private'))
);

-- 审核流水：与 audit_logs 分开，字段面向审核业务，投诉时可追溯每次判定
create table review_logs (
    id          bigserial primary key,
    image_id    bigint      not null references images (id) on delete cascade,
    admin_id    bigint references users (id),
    decision    varchar(16) not null,            -- approved|rejected
    reason_code varchar(48),                     -- 机审命中项或人工判定代码
    note        varchar(500),
    created_at  timestamptz not null default now()
);

-- 行为埋点：quota_exceeded / variant_unavailable 是阶段 5 定价唯一依据（方案 5.5）
create table analytics_events (
    id          bigserial primary key,
    event_type  varchar(48) not null,            -- quota_exceeded | variant_unavailable | download_success | search_empty
    user_id     bigint references users (id),
    device_id   bigint references devices (id),
    image_id    bigint references images (id),
    payload     jsonb       not null default '{}'::jsonb,
    occurred_at timestamptz not null default now()
);

create table image_files (
    id               bigserial primary key,
    image_id         bigint      not null references images (id) on delete cascade,
    variant          varchar(16) not null,       -- thumb400|hd1080|qhd2560|original
    width            int         not null,
    height           int         not null,
    format           varchar(8)  not null,       -- webp|avif|jpg
    size_bytes       bigint      not null,
    storage_key      varchar(255) not null,
    storage_provider varchar(16) not null default 'local',
    unique (image_id, variant, format)
);

create table tags (
    id        bigserial primary key,
    name      varchar(64) not null,
    type      varchar(16) not null,              -- style|subject|color|place
    parent_id bigint references tags (id),
    unique (name, type)
);

create table image_tags (
    image_id   bigint      not null references images (id) on delete cascade,
    tag_id     bigint      not null references tags (id) on delete cascade,
    confidence numeric(4, 3),
    origin     varchar(8)  not null default 'auto', -- auto|manual
    primary key (image_id, tag_id)
);

create table collections (
    id             bigserial primary key,
    title          varchar(120) not null,
    cover_image_id bigint references images (id),
    sort           int          not null default 0,
    publish_at     timestamptz,
    status         varchar(16)  not null default 'draft'
);

create table collection_items (
    collection_id bigint not null references collections (id) on delete cascade,
    image_id      bigint not null references images (id) on delete cascade,
    sort          int    not null default 0,
    primary key (collection_id, image_id)
);

create table favorite_folders (
    id      bigserial primary key,
    user_id bigint      not null references users (id) on delete cascade,
    name    varchar(64) not null,
    sort    int         not null default 0
);

create table favorites (
    id         bigserial primary key,
    user_id    bigint      not null references users (id) on delete cascade,
    image_id   bigint      not null references images (id) on delete cascade,
    folder_id  bigint references favorite_folders (id) on delete set null,
    created_at timestamptz not null default now(),
    unique (user_id, image_id)
);

create table download_logs (
    id        bigserial primary key,
    user_id   bigint references users (id),
    device_id bigint references devices (id),
    image_id  bigint      not null references images (id),
    variant   varchar(16) not null,
    ip        varchar(64),
    created_at timestamptz not null default now()
);

-- 首版不收费，但表结构与权益接口先建好，阶段 5 只改数据不改结构（方案 5.5）
create table products (
    id            bigserial primary key,
    name          varchar(64) not null,
    type          varchar(16) not null,          -- subscription|lifetime
    duration_days int,
    price_cents   int         not null,
    platform_sku  varchar(128),
    status        varchar(16) not null default 'draft'
);

create table orders (
    id             bigserial primary key,
    user_id        bigint      not null references users (id),
    product_id     bigint      not null references products (id),
    amount_cents   int         not null,
    channel        varchar(16) not null,
    channel_txn_id varchar(128) unique,
    status         varchar(16) not null default 'created',
    paid_at        timestamptz,
    refund_at      timestamptz
);

create table memberships (
    id         bigserial primary key,
    user_id    bigint      not null references users (id),
    product_id bigint      not null references products (id),
    start_at   timestamptz not null,
    end_at     timestamptz,
    status     varchar(16) not null default 'active'
);

-- 配额落 Redis 为准，此表用于对账与审计。
-- 用 scope + subject_id 而非外键对，是因为游客没有 user_id：外键列组合作主键会强制 NOT NULL，
-- 导致游客行无法写入。
create table daily_quota (
    id         bigserial primary key,
    scope      varchar(8)  not null,             -- guest|user
    subject_id varchar(64) not null,             -- device_fp 或 users.id
    quota_date date        not null,
    used_count int         not null default 0,
    unique (scope, subject_id, quota_date)
);

create table audit_logs (
    id          bigserial primary key,
    admin_id    bigint references users (id),
    action      varchar(48) not null,
    target_type varchar(32) not null,
    target_id   bigint,
    detail      jsonb,
    created_at  timestamptz not null default now()
);

-- 索引：检索与后台列表的主路径（方案 6.2 / 7.6）
create index idx_images_status_cat_created on images (status, visibility, category_id, created_at desc);
create index idx_images_rights_gin on images using gin (rights_flags);
create index idx_image_tags_tag on image_tags (tag_id);
create index idx_download_logs_user_created on download_logs (user_id, created_at desc);
create index idx_favorites_user_created on favorites (user_id, created_at desc);
create index idx_ingest_items_stage on ingest_items (stage, status);
create index idx_review_logs_image on review_logs (image_id, created_at desc);
create index idx_analytics_events_type_time on analytics_events (event_type, occurred_at desc);

