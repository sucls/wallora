-- 图片命名词库：把原先硬编码在 ImageTitleGenerator 里的氛围词库迁入数据库，供管理端在线维护。
-- title_themes：主题（对应分类 slug），独立短标题概率、启用状态与排序；
-- title_terms：词条（prefix 修饰意象 / suffix 主体名词 / standalone 独立标题）；
-- title_theme_aliases：分类 slug 或中文名别名 → 主题的匹配规则。
-- 后续若接入第三方命名 API 或按图调用 AI 取名，只在词库为空/兜底时回落到本词库，表结构不变。

create table if not exists title_themes (
    theme_key          varchar(32) primary key,
    name               varchar(64) not null,
    standalone_percent smallint    not null default 14 check (standalone_percent between 0 and 100),
    enabled            boolean     not null default true,
    sort               integer     not null default 0,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now()
);

create table if not exists title_terms (
    id         bigserial primary key,
    theme_key  varchar(32) not null references title_themes (theme_key) on delete cascade,
    kind       varchar(16) not null check (kind in ('prefix', 'suffix', 'standalone')),
    term       varchar(32) not null,
    enabled    boolean     not null default true,
    created_at timestamptz not null default now(),
    unique (theme_key, kind, term)
);

create table if not exists title_theme_aliases (
    id         bigserial primary key,
    theme_key  varchar(32) not null references title_themes (theme_key) on delete cascade,
    alias      varchar(64) not null unique,
    created_at timestamptz not null default now()
);

create index if not exists idx_title_terms_theme_kind on title_terms (theme_key, kind);
create index if not exists idx_title_theme_aliases_theme on title_theme_aliases (theme_key);

-- 主题种子（默认独立短标题概率 14%，与迁移前代码一致）
insert into title_themes (theme_key, name, standalone_percent, enabled, sort) values
    ('anime', '动漫', 14, true, 0),
    ('3d', '3D', 14, true, 1),
    ('cg', 'CG', 14, true, 2),
    ('modern', '现代', 14, true, 3),
    ('cute', '可爱', 14, true, 4),
    ('costume', '古装', 14, true, 5),
    ('featured', '精选', 14, true, 6)
on conflict (theme_key) do nothing;

-- ── anime ────────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('anime', 'prefix', '星海'), ('anime', 'prefix', '绯色'), ('anime', 'prefix', '青空'), ('anime', 'prefix', '焰火'), ('anime', 'prefix', '樱落'),
    ('anime', 'prefix', '月下'), ('anime', 'prefix', '银发'), ('anime', 'prefix', '深海'), ('anime', 'prefix', '星屑'), ('anime', 'prefix', '彼岸'),
    ('anime', 'prefix', '云上'), ('anime', 'prefix', '夏日'), ('anime', 'prefix', '薄雾'), ('anime', 'prefix', '蓝调'), ('anime', 'prefix', '轻羽'),
    ('anime', 'prefix', '暮色'), ('anime', 'prefix', '晨光'), ('anime', 'prefix', '微光'), ('anime', 'prefix', '风之'), ('anime', 'prefix', '琉璃'),
    ('anime', 'suffix', '旅人'), ('anime', 'suffix', '黄昏'), ('anime', 'suffix', '信使'), ('anime', 'suffix', '花影'), ('anime', 'suffix', '回声'),
    ('anime', 'suffix', '少女'), ('anime', 'suffix', '之夜'), ('anime', 'suffix', '梦境'), ('anime', 'suffix', '时分'), ('anime', 'suffix', '约定'),
    ('anime', 'suffix', '列车'), ('anime', 'suffix', '微风'), ('anime', 'suffix', '灯火'), ('anime', 'suffix', '独白'), ('anime', 'suffix', '序曲'),
    ('anime', 'suffix', '幻想'), ('anime', 'suffix', '物语'), ('anime', 'suffix', '心事'),
    ('anime', 'standalone', '风起时'), ('anime', 'standalone', '花火之夜'), ('anime', 'standalone', '樱吹雪'),
    ('anime', 'standalone', '晴空下'), ('anime', 'standalone', '星之海'), ('anime', 'standalone', '星语心愿'), ('anime', 'standalone', '夏日祭')
on conflict (theme_key, kind, term) do nothing;

-- ── 3d ───────────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('3d', 'prefix', '琉璃'), ('3d', 'prefix', '霓虹'), ('3d', 'prefix', '机械'), ('3d', 'prefix', '光轮'), ('3d', 'prefix', '未来'),
    ('3d', 'prefix', '幻境'), ('3d', 'prefix', '量子'), ('3d', 'prefix', '星环'), ('3d', 'prefix', '赛博'), ('3d', 'prefix', '引力'),
    ('3d', 'prefix', '晶体'), ('3d', 'prefix', '脉冲'), ('3d', 'prefix', '矩阵'), ('3d', 'prefix', '全息'), ('3d', 'prefix', '电弧'),
    ('3d', 'prefix', '钛金'), ('3d', 'prefix', '光轨'), ('3d', 'prefix', '零度'), ('3d', 'prefix', '折叠'), ('3d', 'prefix', '悬浮'),
    ('3d', 'suffix', '之瞳'), ('3d', 'suffix', '造物'), ('3d', 'suffix', '之心'), ('3d', 'suffix', '骑士'), ('3d', 'suffix', '信标'),
    ('3d', 'suffix', '方舟'), ('3d', 'suffix', '花园'), ('3d', 'suffix', '守望'), ('3d', 'suffix', '都市'), ('3d', 'suffix', '纪元'),
    ('3d', 'suffix', '引擎'), ('3d', 'suffix', '投影'), ('3d', 'suffix', '棱镜'), ('3d', 'suffix', '协议'), ('3d', 'suffix', '轨迹'),
    ('3d', 'suffix', '幻梦'), ('3d', 'suffix', '空间'), ('3d', 'suffix', '风暴'), ('3d', 'suffix', '立方'), ('3d', 'suffix', '核心'),
    ('3d', 'standalone', '光年'), ('3d', 'standalone', '超频'), ('3d', 'standalone', '零点'), ('3d', 'standalone', '数据海'), ('3d', 'standalone', '硅基梦')
on conflict (theme_key, kind, term) do nothing;

-- ── cg ───────────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('cg', 'prefix', '史诗'), ('cg', 'prefix', '霜月'), ('cg', 'prefix', '流金'), ('cg', 'prefix', '暗夜'), ('cg', 'prefix', '苍穹'),
    ('cg', 'prefix', '龙脊'), ('cg', 'prefix', '极光'), ('cg', 'prefix', '冰封'), ('cg', 'prefix', '熔火'), ('cg', 'prefix', '远古'),
    ('cg', 'prefix', '星陨'), ('cg', 'prefix', '荒原'), ('cg', 'prefix', '圣光'), ('cg', 'prefix', '迷雾'), ('cg', 'prefix', '深渊'),
    ('cg', 'prefix', '风暴'), ('cg', 'prefix', '黄昏'), ('cg', 'prefix', '寒霜'), ('cg', 'prefix', '铁血'), ('cg', 'prefix', '战歌'),
    ('cg', 'suffix', '原野'), ('cg', 'suffix', '之城'), ('cg', 'suffix', '圣殿'), ('cg', 'suffix', '王座'), ('cg', 'suffix', '之翼'),
    ('cg', 'suffix', '山谷'), ('cg', 'suffix', '圣域'), ('cg', 'suffix', '远征'), ('cg', 'suffix', '战神'), ('cg', 'suffix', '边境'),
    ('cg', 'suffix', '要塞'), ('cg', 'suffix', '誓约'), ('cg', 'suffix', '荣光'), ('cg', 'suffix', '之眼'), ('cg', 'suffix', '奇境'),
    ('cg', 'suffix', '巨像'), ('cg', 'suffix', '长河'), ('cg', 'suffix', '裂谷'), ('cg', 'suffix', '传说'), ('cg', 'suffix', '壁垒'),
    ('cg', 'standalone', '极夜'), ('cg', 'standalone', '神谕'), ('cg', 'standalone', '龙吟'), ('cg', 'standalone', '冰与火'), ('cg', 'standalone', '远征军')
on conflict (theme_key, kind, term) do nothing;

-- ── modern ───────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('modern', 'prefix', '都市'), ('modern', 'prefix', '极简'), ('modern', 'prefix', '玻璃'), ('modern', 'prefix', '白昼'), ('modern', 'prefix', '暖阳'),
    ('modern', 'prefix', '静默'), ('modern', 'prefix', '街头'), ('modern', 'prefix', '流线'), ('modern', 'prefix', '晨雾'), ('modern', 'prefix', '柔光'),
    ('modern', 'prefix', '斑马'), ('modern', 'prefix', '日常'), ('modern', 'prefix', '城市'), ('modern', 'prefix', '夜色'), ('modern', 'prefix', '蓝色'),
    ('modern', 'prefix', '琥珀'), ('modern', 'prefix', '浅灰'), ('modern', 'prefix', '慢调'),
    ('modern', 'suffix', '微光'), ('modern', 'suffix', '午后'), ('modern', 'suffix', '森林'), ('modern', 'suffix', '诗行'), ('modern', 'suffix', '窗边'),
    ('modern', 'suffix', '几何'), ('modern', 'suffix', '剪影'), ('modern', 'suffix', '之城'), ('modern', 'suffix', '街角'), ('modern', 'suffix', '片段'),
    ('modern', 'suffix', '时刻'), ('modern', 'suffix', '手记'), ('modern', 'suffix', '建筑'), ('modern', 'suffix', '阳台'), ('modern', 'suffix', '咖啡'),
    ('modern', 'suffix', '温度'), ('modern', 'suffix', '晴天'), ('modern', 'suffix', '微风'), ('modern', 'suffix', '独白'), ('modern', 'suffix', '节拍'),
    ('modern', 'standalone', '慢生活'), ('modern', 'standalone', '下雨天'), ('modern', 'standalone', '通勤路'),
    ('modern', 'standalone', '便利店'), ('modern', 'standalone', '不赶时间')
on conflict (theme_key, kind, term) do nothing;

-- ── cute ─────────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('cute', 'prefix', '软糖'), ('cute', 'prefix', '奶油'), ('cute', 'prefix', '橘味'), ('cute', 'prefix', '毛绒'), ('cute', 'prefix', '甜梦'),
    ('cute', 'prefix', '草莓'), ('cute', 'prefix', '蜜桃'), ('cute', 'prefix', '奶盖'), ('cute', 'prefix', '棉花'), ('cute', 'prefix', '焦糖'),
    ('cute', 'prefix', '糯米'), ('cute', 'prefix', '星星'), ('cute', 'prefix', '粉红'), ('cute', 'prefix', '小熊'), ('cute', 'prefix', '糯叽'),
    ('cute', 'prefix', '糖果'), ('cute', 'prefix', '泡泡'), ('cute', 'prefix', '奶糖'), ('cute', 'prefix', '软萌'), ('cute', 'prefix', '白桃'),
    ('cute', 'suffix', '云朵'), ('cute', 'suffix', '小兔'), ('cute', 'suffix', '汽水'), ('cute', 'suffix', '冰沙'), ('cute', 'suffix', '布丁'),
    ('cute', 'suffix', '泡芙'), ('cute', 'suffix', '甜筒'), ('cute', 'suffix', '蜜罐'), ('cute', 'suffix', '抱抱'), ('cute', 'suffix', '午睡'),
    ('cute', 'suffix', '日记'), ('cute', 'suffix', '团子'), ('cute', 'suffix', '饼干'), ('cute', 'suffix', '奶茶'), ('cute', 'suffix', '派对'),
    ('cute', 'suffix', '梦游'), ('cute', 'suffix', '时光'),
    ('cute', 'standalone', '摸摸头'), ('cute', 'standalone', '甜度超标'), ('cute', 'standalone', '好天气'),
    ('cute', 'standalone', '软乎乎'), ('cute', 'standalone', '晚安'), ('cute', 'standalone', '贴贴'), ('cute', 'standalone', '快乐星球')
on conflict (theme_key, kind, term) do nothing;

-- ── costume ──────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('costume', 'prefix', '青衫'), ('costume', 'prefix', '墨染'), ('costume', 'prefix', '朱砂'), ('costume', 'prefix', '长安'), ('costume', 'prefix', '故梦'),
    ('costume', 'prefix', '江南'), ('costume', 'prefix', '西窗'), ('costume', 'prefix', '锦绣'), ('costume', 'prefix', '浮生'), ('costume', 'prefix', '洛水'),
    ('costume', 'prefix', '听雪'), ('costume', 'prefix', '玉笛'), ('costume', 'prefix', '醉月'), ('costume', 'prefix', '云裳'), ('costume', 'prefix', '松风'),
    ('costume', 'prefix', '鹤归'), ('costume', 'prefix', '金陵'), ('costume', 'prefix', '秋水'),
    ('costume', 'suffix', '故人'), ('costume', 'suffix', '烟雨'), ('costume', 'suffix', '长歌'), ('costume', 'suffix', '前尘'), ('costume', 'suffix', '红妆'),
    ('costume', 'suffix', '惊鸿'), ('costume', 'suffix', '折扇'), ('costume', 'suffix', '青瓷'), ('costume', 'suffix', '夜宴'), ('costume', 'suffix', '剑影'),
    ('costume', 'suffix', '琴声'), ('costume', 'suffix', '画屏'), ('costume', 'suffix', '芳华'), ('costume', 'suffix', '琼楼'), ('costume', 'suffix', '归途'),
    ('costume', 'suffix', '春色'), ('costume', 'suffix', '晚风'), ('costume', 'suffix', '流年'), ('costume', 'suffix', '侠客'), ('costume', 'suffix', '诗篇'),
    ('costume', 'standalone', '不渡'), ('costume', 'standalone', '相思'), ('costume', 'standalone', '长安月'),
    ('costume', 'standalone', '故人来'), ('costume', 'standalone', '一剑霜')
on conflict (theme_key, kind, term) do nothing;

-- ── featured ─────────────────────────────────────────────────────────────────
insert into title_terms (theme_key, kind, term) values
    ('featured', 'prefix', '流光'), ('featured', 'prefix', '山野'), ('featured', 'prefix', '星河'), ('featured', 'prefix', '静谧'), ('featured', 'prefix', '落日'),
    ('featured', 'prefix', '雾中'), ('featured', 'prefix', '极夜'), ('featured', 'prefix', '花间'), ('featured', 'prefix', '微光'), ('featured', 'prefix', '蓝色'),
    ('featured', 'prefix', '琥珀'), ('featured', 'prefix', '失重'), ('featured', 'prefix', '月面'), ('featured', 'prefix', '玻璃'), ('featured', 'prefix', '深夜'),
    ('featured', 'prefix', '晨曦'), ('featured', 'prefix', '远山'), ('featured', 'prefix', '云端'), ('featured', 'prefix', '旧时'), ('featured', 'prefix', '流星'),
    ('featured', 'prefix', '镜中'), ('featured', 'prefix', '薄暮'), ('featured', 'prefix', '素白'), ('featured', 'prefix', '暖色'), ('featured', 'prefix', '浮岛'),
    ('featured', 'prefix', '星野'),
    ('featured', 'suffix', '夜幕'), ('featured', 'suffix', '漫步'), ('featured', 'suffix', '倒影'), ('featured', 'suffix', '庭院'), ('featured', 'suffix', '余晖'),
    ('featured', 'suffix', '森林'), ('featured', 'suffix', '私语'), ('featured', 'suffix', '边界'), ('featured', 'suffix', '海岸'), ('featured', 'suffix', '时刻'),
    ('featured', 'suffix', '黄昏'), ('featured', 'suffix', '花园'), ('featured', 'suffix', '霓虹'), ('featured', 'suffix', '序曲'), ('featured', 'suffix', '之城'),
    ('featured', 'suffix', '晚风'), ('featured', 'suffix', '花火'), ('featured', 'suffix', '回廊'), ('featured', 'suffix', '心事'), ('featured', 'suffix', '来信'),
    ('featured', 'suffix', '花开'),
    ('featured', 'standalone', '霜降'), ('featured', 'standalone', '雾凇'), ('featured', 'standalone', '镜中城'), ('featured', 'standalone', '流星雨'),
    ('featured', 'standalone', '风起时'), ('featured', 'standalone', '云端之上'), ('featured', 'standalone', '旧时光'), ('featured', 'standalone', '山海之间'),
    ('featured', 'standalone', '极夜之光'), ('featured', 'standalone', '远山如黛'), ('featured', 'standalone', '光年之外')
on conflict (theme_key, kind, term) do nothing;

-- 别名种子（分类 slug 片段或中文分类名包含即命中；按最长别名优先匹配）
insert into title_theme_aliases (theme_key, alias) values
    ('anime', 'acg'), ('anime', 'comic'), ('anime', 'manga'), ('anime', 'illustration'),
    ('anime', '动漫'), ('anime', '二次元'), ('anime', '漫画'), ('anime', '插画'),
    ('3d', 'cyber'), ('3d', 'sci'), ('3d', '三维'), ('3d', '科幻'),
    ('cg', 'fantasy'), ('cg', 'epic'), ('cg', '奇幻'), ('cg', '史诗'),
    ('modern', 'city'), ('modern', 'urban'), ('modern', 'minimal'),
    ('modern', '现代'), ('modern', '都市'), ('modern', '极简'),
    ('cute', 'kawaii'), ('cute', '可爱'), ('cute', '萌'), ('cute', '少女'),
    ('costume', 'ancient'), ('costume', 'guofeng'), ('costume', 'hanfu'),
    ('costume', '古装'), ('costume', '古风'), ('costume', '国风'), ('costume', '汉服'),
    ('featured', 'nature'), ('featured', 'landscape'),
    ('featured', '精选'), ('featured', '风景'), ('featured', '自然')
on conflict (alias) do nothing;
