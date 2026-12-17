-- 图片物理删除支持：历史记录类外键改为 ON DELETE SET NULL，避免删除图片时被 download_logs / analytics_events 阻塞；
-- 专题封面引用图片删除后自动置空。
alter table analytics_events drop constraint if exists analytics_events_image_id_fkey;
alter table analytics_events
    add constraint analytics_events_image_id_fkey
    foreign key (image_id) references images (id) on delete set null;

alter table collections drop constraint if exists collections_cover_image_id_fkey;
alter table collections
    add constraint collections_cover_image_id_fkey
    foreign key (cover_image_id) references images (id) on delete set null;

alter table download_logs drop constraint if exists download_logs_image_id_fkey;
alter table download_logs alter column image_id drop not null;
alter table download_logs
    add constraint download_logs_image_id_fkey
    foreign key (image_id) references images (id) on delete set null;
