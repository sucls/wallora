-- V21：图源官网地址（图源管理展示与「访问官网」入口）
alter table ingest_sources add column if not exists homepage_url varchar(512);

update ingest_sources
set homepage_url = case name
    when 'cleveland' then 'https://www.clevelandart.org/'
    when 'cleveland-decl' then 'https://www.clevelandart.org/'
    when 'unsplash' then 'https://unsplash.com/'
    when 'pixabay' then 'https://pixabay.com/'
    when 'facebook' then 'https://www.facebook.com/'
    when 'x-twitter' then 'https://x.com/'
    when 'qq-channel' then 'https://pd.qq.com/'
    when 'met' then 'https://www.metmuseum.org/'
    when 'nasa' then 'https://images.nasa.gov/'
    when 'tieba' then 'https://tieba.baidu.com/'
    else null end
where homepage_url is null
  and name in ('cleveland', 'cleveland-decl', 'unsplash', 'pixabay', 'facebook',
               'x-twitter', 'qq-channel', 'met', 'nasa', 'tieba');
