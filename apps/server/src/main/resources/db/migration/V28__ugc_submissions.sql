-- V28: 用户上传共享（UGC 投稿）。登录用户选图投稿，先审后发，不直接进入公开内容库。
-- 通过后由管理端审核创建 cms_images 记录并异步生成派生图；驳回/撤回保留审计记录，删除对象存储文件。

create table if not exists cms_image_submissions (
    id             bigserial primary key,
    user_id        bigint       not null,
    title          varchar(200) not null,
    category_id    bigint,
    notes          text         not null default '',
    original_key   varchar(255) not null,
    content_type   varchar(64)  not null,
    file_size      bigint       not null,
    sha256         varchar(64)  not null,
    width          integer      not null,
    height         integer      not null,
    status         varchar(16)  not null default 'PENDING',
    image_id       bigint       references cms_images (id) on delete set null,
    review_reason  varchar(255),
    reviewed_by    bigint,
    reviewed_at    timestamptz,
    created_at     timestamptz  not null default now(),
    updated_at     timestamptz  not null default now(),
    constraint chk_submission_status check (status in ('PENDING', 'APPROVED', 'REJECTED', 'REVOKED'))
);

create index if not exists idx_submissions_user_time on cms_image_submissions (user_id, created_at desc);
create index if not exists idx_submissions_status_time on cms_image_submissions (status, created_at desc);
create unique index if not exists uq_submissions_active_hash
    on cms_image_submissions (user_id, sha256)
    where status in ('PENDING', 'APPROVED');
