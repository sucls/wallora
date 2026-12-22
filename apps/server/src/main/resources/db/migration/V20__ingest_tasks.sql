-- V20：采集任务定义（ingest_tasks）与批次关联（ingest_batches.task_id）
-- 任务 = 可复用的采集配置（图源 / 检索词 / 归入分类 / 最多处理条数）；
-- 每次「执行任务」或「运行采集」都会生成一条 ingest_batches 执行日志并回写 task_id。
create table if not exists ingest_tasks (
    id            bigserial    primary key,
    name          varchar(120) not null,
    source_id     bigint       not null,
    query         varchar(255) not null default '',
    category_id   bigint,
    max_items     integer      not null default 20,
    enabled       boolean      not null default true,
    last_run_at   timestamptz,
    last_batch_id bigint,
    created_at    timestamptz  not null default now(),
    updated_at    timestamptz  not null default now()
);

create index if not exists idx_ingest_tasks_source on ingest_tasks (source_id);

alter table ingest_batches add column if not exists task_id bigint;
create index if not exists idx_ingest_batches_task on ingest_batches (task_id);
