-- 分类两级（类目 -> 分类）、外部检索关键词与首版演示分类树。
-- 分类是数据不是枚举：新增分类只插一行；检索关键词供外部图源按分类采集时填入 {query}。

alter table categories add column if not exists search_keyword varchar(128);

-- 一级：类目（parent_id 为空）
insert into categories (name, slug, sort, status, search_keyword) values
    ('插画与动漫', 'illustration-anime', 0, 'active', 'anime illustration'),
    ('三维与概念', '3d-concept', 1, 'active', '3d render'),
    ('现代与精选', 'modern-featured', 2, 'active', 'minimal wallpaper')
on conflict (slug) do update
    set parent_id = null,
        sort = excluded.sort,
        status = 'active',
        search_keyword = coalesce(categories.search_keyword, excluded.search_keyword);

-- 二级：分类（与本地素材既有 slug 对齐，已有图片无需迁移）
insert into categories (name, slug, sort, status, parent_id, search_keyword) values
    ('动漫', 'anime', 0, 'active', (select id from categories where slug = 'illustration-anime'), 'anime'),
    ('可爱', 'cute', 1, 'active', (select id from categories where slug = 'illustration-anime'), 'cute illustration'),
    ('3D', '3d', 0, 'active', (select id from categories where slug = '3d-concept'), '3d render'),
    ('CG', 'cg', 1, 'active', (select id from categories where slug = '3d-concept'), 'concept art'),
    ('现代', 'modern', 0, 'active', (select id from categories where slug = 'modern-featured'), 'minimal wallpaper'),
    ('精选', 'featured', 1, 'active', (select id from categories where slug = 'modern-featured'), 'wallpaper')
on conflict (slug) do update
    set parent_id = excluded.parent_id,
        sort = excluded.sort,
        search_keyword = coalesce(excluded.search_keyword, categories.search_keyword);
