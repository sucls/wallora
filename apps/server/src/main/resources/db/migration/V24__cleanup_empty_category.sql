-- 清理 V22 调整后已无子分类且无图片的空大类「插画与动漫」（其 5 个二级分类已迁入「二次元」）
-- 幂等：仅当该大类不存在子分类与图片时才删除；其关联的命名主题分类绑定由外键级联清理。

delete from cms_categories p
 where p.slug = 'illustration-anime'
   and p.parent_id is null
   and not exists (select 1 from cms_categories c where c.parent_id = p.id)
   and not exists (select 1 from cms_images i where i.category_id = p.id);
