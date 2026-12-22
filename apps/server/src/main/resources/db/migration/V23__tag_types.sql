-- 标签类型字典（V23）：标签类型由写死的 4 个枚举改为可维护字典（V22 前为 style/subject/color/place）
-- 字段：code 类型编码（与 cms_tags.type 对应，≤16 字符）、label 展示名、color 显示颜色、weight 命名主题匹配权重、sort 排序

create table if not exists cms_tag_types (
    code        varchar(16)  not null,
    label       varchar(32)  not null,
    color       varchar(16)  not null default 'default',
    weight      integer      not null default 1,
    sort        integer      not null default 0,
    constraint cms_tag_types_pkey primary key (code)
);

insert into cms_tag_types (code, label, color, weight, sort) values
    ('style',   '风格', 'geekblue', 3, 0),
    ('subject', '主体', 'cyan',     3, 1),
    ('color',   '颜色', 'magenta',  1, 2),
    ('place',   '地点', 'gold',     2, 3)
on conflict (code) do nothing;
