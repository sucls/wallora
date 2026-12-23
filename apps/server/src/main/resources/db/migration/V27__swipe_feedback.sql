-- V27: 移动端「翻看」探探式左右滑动反馈与偏好权重。
-- 游客按 device_fp 隔离，登录用户按 user_id 隔离；like 自动收藏（仅登录用户）、dislike 仅降权。
-- 偏好权重只作用于 /api/v1/swipe/feed 队列，不影响公开列表与搜索排序。

create table if not exists cms_swipe_feedbacks (
    id             bigserial primary key,
    user_id        bigint,
    device_fp      varchar(64) not null,
    image_id       bigint      not null references cms_images (id) on delete cascade,
    action         varchar(16) not null check (action in ('like', 'dislike')),
    auto_favorite  boolean     not null default false,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now()
);

create unique index if not exists uq_swipe_feedback_user
    on cms_swipe_feedbacks (user_id, image_id) where user_id is not null;
create unique index if not exists uq_swipe_feedback_guest
    on cms_swipe_feedbacks (device_fp, image_id) where user_id is null;
create index if not exists idx_swipe_feedback_fp_time
    on cms_swipe_feedbacks (device_fp, created_at desc);
create index if not exists idx_swipe_feedback_image
    on cms_swipe_feedbacks (image_id);

create table if not exists cms_swipe_preferences (
    id          bigserial primary key,
    user_id     bigint,
    device_fp   varchar(64) not null,
    dimension   varchar(16) not null check (dimension in ('category', 'tag')),
    ref_id      bigint      not null,
    score       integer     not null default 0,
    updated_at  timestamptz not null default now()
);

create unique index if not exists uq_swipe_pref_user
    on cms_swipe_preferences (user_id, dimension, ref_id) where user_id is not null;
create unique index if not exists uq_swipe_pref_guest
    on cms_swipe_preferences (device_fp, dimension, ref_id) where user_id is null;
