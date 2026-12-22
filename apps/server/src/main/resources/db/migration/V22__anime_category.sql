-- 新增独立一级大类「二次元」（V22）
-- 原「插画与动漫」下的 动漫/可爱/插画/古风/像素 迁入「二次元」，并补充 Cosplay、洛丽塔、美少女、JK制服、汉服、游戏CG。
-- 幂等：可安全重复执行（按 slug 冲突跳过 / 更新为固定值）。

-- 1) 新建一级类目（置顶），其余一级类目顺延
insert into cms_categories (name, slug, sort, status, search_keyword)
values ('二次元', 'anime-culture', 0, 'active', 'anime cosplay lolita')
on conflict (slug) do nothing;

update cms_categories set sort = 1 where slug = 'illustration-anime';
update cms_categories set sort = 2 where slug = '3d-concept';
update cms_categories set sort = 3 where slug = 'modern-featured';
update cms_categories set sort = 4 where slug = 'nature-landscape';
update cms_categories set sort = 5 where slug = 'lifestyle';
update cms_categories set sort = 6 where slug = 'art-fantasy';
update cms_categories set sort = 7 where slug = 'minimal-abstract';
update cms_categories set sort = 8 where slug = 'people';
update cms_categories set sort = 9 where slug = 'tech-game';

-- 2) 把原「插画与动漫」下的 5 个二级分类迁入「二次元」（图片挂在二级分类上，随分类一起归入新大类）
update cms_categories c
   set parent_id = p.id
  from cms_categories p
 where p.slug = 'anime-culture'
   and c.parent_id = (select id from cms_categories where slug = 'illustration-anime');

-- 3) 新增 6 个二级分类
insert into cms_categories (name, slug, sort, status, search_keyword, parent_id)
select v.name, v.slug, v.sort, 'active', v.search_keyword, p.id
  from (values
    ('Cosplay', 'cosplay', 5, 'cosplay costume'),
    ('洛丽塔', 'lolita', 6, 'lolita dress'),
    ('美少女', 'bishoujo', 7, 'bishoujo anime girl'),
    ('JK制服', 'jk-uniform', 8, 'jk uniform school girl'),
    ('汉服', 'hanfu', 9, 'hanfu chinese costume'),
    ('游戏CG', 'game-cg', 10, 'game cg illustration')
  ) as v(name, slug, sort, search_keyword)
  join cms_categories p on p.slug = 'anime-culture'
 where true
on conflict (slug) do nothing;
