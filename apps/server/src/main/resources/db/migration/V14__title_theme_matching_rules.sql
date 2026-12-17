-- 命名主题的匹配规则扩展：主题可显式关联分类（大类或小类）与标签，用于随机命名时解析主题。
-- title_theme_categories：主题 ↔ 分类（任意层级；执行时先直属分类、再父级类目）；
-- title_theme_tags：主题 ↔ 标签（图片标签与主题关联标签命中时按类型加权计分）。
-- 解析优先级：直属分类绑定 → 父级类目绑定 → 标签加权匹配 → 历史 slug/别名规则 → 默认主题 featured。

create table if not exists title_theme_categories (
    id          bigserial primary key,
    theme_key   varchar(32) not null references title_themes (theme_key) on delete cascade,
    category_id bigint      not null references categories (id) on delete cascade,
    created_at  timestamptz not null default now(),
    unique (theme_key, category_id)
);

create table if not exists title_theme_tags (
    id         bigserial primary key,
    theme_key  varchar(32) not null references title_themes (theme_key) on delete cascade,
    tag_id     bigint      not null references tags (id) on delete cascade,
    created_at timestamptz not null default now(),
    unique (theme_key, tag_id)
);

create index if not exists idx_title_theme_categories_category
    on title_theme_categories (category_id);
create index if not exists idx_title_theme_categories_theme
    on title_theme_categories (theme_key);
create index if not exists idx_title_theme_tags_theme
    on title_theme_tags (theme_key);
create index if not exists idx_title_theme_tags_tag
    on title_theme_tags (tag_id);

-- ── 回填分类绑定：与 V13 之前 slug 精确 / 别名命中的结果保持一致 ────────────────
insert into title_theme_categories (theme_key, category_id)
select v.theme_key, c.id
  from (values
    ('anime', 'anime'),
    ('anime', 'illustration'),
    ('cute', 'cute'),
    ('cute', 'pets'),
    ('costume', 'chinese-style'),
    ('3d', '3d'),
    ('3d', 'sci-fi'),
    ('3d', 'cyberpunk'),
    ('cg', 'cg'),
    ('cg', 'fantasy'),
    ('modern', 'modern'),
    ('modern', 'minimal'),
    ('featured', 'featured'),
    ('featured', 'landscape')
  ) as v(theme_key, category_slug)
  join title_themes t on t.theme_key = v.theme_key
  join categories c on c.slug = v.category_slug
on conflict (theme_key, category_id) do nothing;

-- ── 回填标签关联：图片已有标签时，分类未绑定（或绑定多个主题）可按标签挑选主题 ──
insert into title_theme_tags (theme_key, tag_id)
select v.theme_key, t.id
  from (values
    -- anime 动漫：二次元、治愈、梦幻类
    ('anime', 'style', '动漫'),
    ('anime', 'style', '插画'),
    ('anime', 'style', '治愈'),
    ('anime', 'style', '梦幻'),
    ('anime', 'style', '扁平'),
    ('anime', 'subject', '少女'),
    ('anime', 'subject', '少年'),
    ('anime', 'subject', '人物'),
    -- cute 可爱：萌宠、软萌元素
    ('cute', 'style', '可爱'),
    ('cute', 'subject', '兔子'),
    ('cute', 'subject', '猫'),
    ('cute', 'subject', '狗'),
    ('cute', 'subject', '狐狸'),
    ('cute', 'subject', '鸟'),
    ('cute', 'subject', '爱心'),
    -- costume 古装：国风、水墨、古镇
    ('costume', 'style', '古风'),
    ('costume', 'style', '国风'),
    ('costume', 'style', '水墨'),
    ('costume', 'place', '古镇'),
    -- 3d 三维：机甲、科幻、赛博、太空
    ('3d', 'style', '3D'),
    ('3d', 'style', '赛博朋克'),
    ('3d', 'style', '科幻'),
    ('3d', 'style', '暗黑'),
    ('3d', 'subject', '机甲'),
    ('3d', 'subject', '机器人'),
    ('3d', 'subject', '宇航员'),
    ('3d', 'place', '太空'),
    ('3d', 'place', '云端'),
    -- cg 概念：写实、奇幻、史诗感
    ('cg', 'style', 'CG'),
    ('cg', 'style', '写实'),
    ('cg', 'style', '复古'),
    ('cg', 'subject', '龙'),
    ('cg', 'subject', '魔法'),
    -- modern 现代：都市、极简、日常场景
    ('modern', 'style', '现代'),
    ('modern', 'style', '极简'),
    ('modern', 'style', '涂鸦'),
    ('modern', 'subject', '城市'),
    ('modern', 'subject', '建筑'),
    ('modern', 'subject', '街道'),
    ('modern', 'subject', '汽车'),
    ('modern', 'subject', '书本'),
    ('modern', 'subject', '音乐'),
    ('modern', 'subject', '咖啡'),
    ('modern', 'place', '咖啡馆'),
    ('modern', 'place', '图书馆'),
    ('modern', 'place', '卧室'),
    ('modern', 'place', '客厅'),
    ('modern', 'place', '车站'),
    ('modern', 'place', '地铁'),
    ('modern', 'place', '校园'),
    -- featured 精选：自然风景与通用氛围
    ('featured', 'style', '水彩'),
    ('featured', 'style', '油画'),
    ('featured', 'style', '手绘'),
    ('featured', 'subject', '星空'),
    ('featured', 'subject', '月亮'),
    ('featured', 'subject', '太阳'),
    ('featured', 'subject', '云朵'),
    ('featured', 'subject', '雨'),
    ('featured', 'subject', '雪'),
    ('featured', 'subject', '花卉'),
    ('featured', 'subject', '树'),
    ('featured', 'subject', '森林'),
    ('featured', 'subject', '山脉'),
    ('featured', 'subject', '海洋'),
    ('featured', 'subject', '烟花'),
    ('featured', 'subject', '夜景'),
    ('featured', 'subject', '黄昏'),
    ('featured', 'subject', '日落'),
    ('featured', 'subject', '春日'),
    ('featured', 'subject', '夏日'),
    ('featured', 'subject', '秋日'),
    ('featured', 'subject', '冬雪'),
    ('featured', 'place', '海边'),
    ('featured', 'place', '森林'),
    ('featured', 'place', '雪山'),
    ('featured', 'place', '沙漠'),
    ('featured', 'place', '草原'),
    ('featured', 'place', '湖泊'),
    ('featured', 'place', '瀑布'),
    ('featured', 'place', '山顶'),
    ('featured', 'place', '云端'),
    ('featured', 'place', '乡村')
  ) as v(theme_key, tag_type, tag_name)
  join title_themes th on th.theme_key = v.theme_key
  join tags t on t.name = v.tag_name and t.type = v.tag_type
on conflict (theme_key, tag_id) do nothing;
