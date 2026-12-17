-- 按模块统一表前缀（V15）
-- sys_   账号与系统：users / roles / role_permissions / devices / audit_logs
-- cms_   内容：categories / images / image_files / tags / image_tags / collections / collection_items /
--               favorite_folders / favorites / review_logs / home_hero_slots / title_* 词库
-- stat_  统计与埋点：analytics_events / download_logs
-- quota_ 配额与权益：products / orders / memberships / daily_quota
-- ingest_ 采集管道：sources（其余 ingest_* 原已带前缀）
-- storage_ 存储配置：storage_settings（原已带前缀）
--
-- 只重命名表与自增序列，保留数据、索引、外键与 Flyway 迁移历史；
-- V1–V14 保持不变（全新库先建旧名，再由此迁移统一改名）。

do $$
declare
    m record;
begin
    for m in
        select *
          from (values
            ('users', 'sys_users'),
            ('roles', 'sys_roles'),
            ('role_permissions', 'sys_role_permissions'),
            ('devices', 'sys_devices'),
            ('audit_logs', 'sys_audit_logs'),
            ('categories', 'cms_categories'),
            ('images', 'cms_images'),
            ('image_files', 'cms_image_files'),
            ('tags', 'cms_tags'),
            ('image_tags', 'cms_image_tags'),
            ('collections', 'cms_collections'),
            ('collection_items', 'cms_collection_items'),
            ('favorite_folders', 'cms_favorite_folders'),
            ('favorites', 'cms_favorites'),
            ('review_logs', 'cms_review_logs'),
            ('home_hero_slots', 'cms_home_hero_slots'),
            ('title_themes', 'cms_title_themes'),
            ('title_terms', 'cms_title_terms'),
            ('title_theme_aliases', 'cms_title_theme_aliases'),
            ('title_theme_categories', 'cms_title_theme_categories'),
            ('title_theme_tags', 'cms_title_theme_tags'),
            ('analytics_events', 'stat_analytics_events'),
            ('download_logs', 'stat_download_logs'),
            ('products', 'quota_products'),
            ('orders', 'quota_orders'),
            ('memberships', 'quota_memberships'),
            ('daily_quota', 'quota_daily_quota'),
            ('sources', 'ingest_sources')
          ) as v(old_name, new_name)
    loop
        if exists (select 1 from information_schema.tables
                    where table_schema = current_schema() and table_name = m.old_name)
           and not exists (select 1 from information_schema.tables
                            where table_schema = current_schema() and table_name = m.new_name) then
            execute format('alter table %I rename to %I', m.old_name, m.new_name);
        end if;
        if exists (select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
                    where c.relkind = 'S' and n.nspname = current_schema()
                      and c.relname = m.old_name || '_id_seq')
           and not exists (select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
                            where c.relkind = 'S' and n.nspname = current_schema()
                              and c.relname = m.new_name || '_id_seq') then
            execute format('alter sequence %I rename to %I',
                           m.old_name || '_id_seq', m.new_name || '_id_seq');
        end if;
    end loop;
end $$;
