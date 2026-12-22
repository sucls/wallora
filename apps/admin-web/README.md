# admin-web · 后台管理端

React + Vite + Ant Design 6 + TanStack Query。面向运营与审核，不做 C 端交互。
布局为固定视口：侧栏与顶栏固定，`.admin-content` 不整体滚动；每个页面用 `.admin-page` 满高骨架，表格页通过 `useTableScrollY` 测量卡片高度并设置 Table `scroll.y`，**表格在表格内部滚动**，页面不产生全局滚动条；图片库的日期分组网格在 `.images-scroll` 内滚动。
视觉：`src/app/theme.ts` 统一主题令牌（品牌蓝 `#1677ff`、8–14px 圆角、`#f3f5f9` 灰底白卡）；深蓝渐变侧栏 + 白色顶栏（折叠、面包屑、头像下拉退出）；登录页为左侧深蓝渐变品牌区 + 右侧极简表单（移动端自动收起品牌区）。
业务规则全部在服务端，本应用只做展示与操作编排。

## 当前已实现

| 页面 | 路由 | 说明 |
|---|---|---|
| 登录 | `/login` | 账号密码登录（`POST /api/v1/auth/login`），进入后按 `/api/v1/auth/me` 的 `permissions` 落到首个有权限页面；角色无任何权限点时显示 403；令牌存 localStorage，`Authorization: Bearer` |
| 工作台 | `/dashboard` | 默认落地页（需 `dashboard:view`，否则跳转首个有权限页面）：4 张指标卡（图源 / 采集批次 / 累计入库 / 分类）、最近采集批次表、图源状态列表 |
| 图片库 | `/content/images` | 6 张可点统计卡（全部 / 已上架 / 待审 / 私有 / 无标签 / 未分类）+ 左侧两级分类筛选 + 工具栏（关键词 / 状态 / 可见性 / 图源）+ 批量操作栏 + 按日期分组复选网格 + 分页（每页 24）。点击卡片打开详情抽屉：大图预览、标题（可点「随机命名」调用后台命名接口〔默认数据库命名词库，传 imageId〕生成候选填入，再保存）/分类/可见性/状态操作（上架/驳回/下架/恢复待审，驳回需原因）、标签增删、规则「智能推荐」标签（主色 + 标题关键词 + 分类）、属性与来源。批量：设为公开/私有、上架/下架/恢复待审、改分类、加/删标签、**删除**（危险组，二次确认）；「按图源批量设置」弹窗对某图源全部图片执行状态操作；详情抽屉右上角提供「删除图片」入口（物理删除，不可恢复，二次确认） |
| 分类管理 | `/content/categories` | 卡片式类目 → 子分类展示（含 slug、检索关键词、图片数、直属/聚合统计）；新增类目、新增二级分类、编辑抽屉（名称、slug、上级类目、检索关键词、排序）；支持搜索过滤 |
| 标签管理 | `/content/tags` | 受控词表列表（风格 / 主体 / 颜色 / 地点）、类型分段筛选、关键词搜索、关联图片数；新增 / 编辑抽屉与删除二次确认（删除会解除图片关联） |
| 命名词库 | `/content/title-lexicon` | 图片「随机命名」的氛围词库（title_themes / title_terms / title_theme_aliases，V14 新增 title_theme_categories / title_theme_tags）：主题卡片条（启用词条计数、独立标题概率、停用态、关联分类/标签数量、提供方标识）+ 词条表（主题 / 类型 / 关键词筛选、启用开关、编辑 / 删除）+ 新增主题 / 新增词条抽屉 + 主题设置抽屉（名称、独立概率、启用、**关联分类** TreeSelect 可绑一级类目或二级分类、**关联标签** 按类型分组多选、别名增删）+「预览取名」弹窗；匹配顺序 直属分类 → 父类目 → 标签加权 → 别名 → 默认主题，改动即时生效 |
| 首屏精选 | `/content/home-hero` | 配置首页首屏精选图片（`cms_home_hero_slots` 表，需 `home:manage`，最多 10 张）：按序槽位卡片（前移 / 后移 / 更换 / 移除），第 3 张之后用分隔标注「仅 APP」；门户 PC 首屏只取前 3 张，APP 首页「编辑精选」横向展示全部；选图抽屉（仅已上架且公开图片，搜索 + 分页 + 序号角标）+ 保存 / 恢复自动；未配置时自动取最新上架 3 张，生效图片不足 3 张时后端自动补齐 |
| 图源管理 | `/ingest/sources` | 图源列表（库内定义 / 默认定义、类型、启用状态、适配器、最近采集）；启停开关；新增 / 编辑抽屉（API / 站点 / 本地目录三类配置 JSON 校验、按类型填入示例、**「配置 JSON」旁「配置说明」浮窗**按类型列出字段含义与校验提示） |
| 采集任务 | `/ingest/batches` | 4 步流程条（选择图源 → 关键词/分类 → 运行采集 → 查看日志与图片）；4 张指标卡（采集日志 / 累计发现 / 累计入库 / 失败条目）；发起采集（图源、关键词、可选归入分类、最多处理条数）；采集日志表（按图源筛选、10s 自动刷新、表内滚动）；运行后自动打开「采集结果」抽屉：上方采集到的图片缩略图墙（点击看原图）+ 下方逐条处理日志（阶段 / 状态 / 尝试次数 / 失败原因） |
| 用户管理 | `/system/users` | 账号列表（昵称/邮箱/手机号、角色、状态、注册时间）；关键词搜索 + 动态角色筛选（来自角色列表）+ 状态分段筛选；行内改角色、启停开关 + **新增用户抽屉**（邮箱/手机号至少一项、密码 8–64 位、昵称、角色）+ **编辑抽屉**（昵称 / 角色 / 状态）；当前账号自身仅可改昵称（防自锁），后端保证至少保留一个启用的管理员 |
| 角色管理 | `/system/roles` | 角色卡片（成员统计、能力范围按权限点中文名展示、内置/自定义标识）+ **新增 / 编辑 / 删除自定义角色**；编辑抽屉按分组勾选 14 个权限点；内置 admin/user 权限不可改、不可删除，仍被账号使用的角色不可删除 |
| 存储管理 | `/system/storage` | 当前存储提供方与本地对象统计（images/raw）；**存储模式切换**（本地磁盘 / 对象存储，立即生效无需重启，切换前自动探测）；**对象存储配置表单**（S3 兼容协议：Endpoint / Region / Bucket / Access Key / Secret Key / Path-style，留空密钥保持原值、密钥不回显）+ **快速模板**（Cloudflare R2 / 阿里云 OSS / 腾讯云 COS / MinIO）；探测连接；同步本地到对象存储（幂等、可强制重传、失败明细）；迁移与切换步骤说明 |

接口契约：`contracts/openapi.yaml` → `npm run gen:api` 生成 `src/services/api-types.ts`（`openapi-typescript`），
服务层只引用生成的 `components['schemas']`，**禁止手写后端结构 interface**。后端接口变更后先改 `contracts/openapi.yaml` 再重新生成。

## 本地运行

```bash
# 1. 启动服务端（默认 17080；需先 docker compose 起 PG/Redis）
#    管理员账号通过环境变量引导创建（首次启动且邮箱未注册时）
cd apps/server
WALLORA_ADMIN_EMAIL=admin@example.test WALLORA_ADMIN_PASSWORD=admin-pass-123 mvn spring-boot:run

# 2. 安装依赖并启动管理端（http://localhost:17000）
cd apps/admin-web
npm install
npm run gen:api
npm run dev
```

- 开发服务器端口 17000，`/api` 与 `/files` 均代理到 `http://localhost:17080`（可用 `VITE_PROXY_TARGET` 覆盖）。
- **请用 `http://localhost:17000` 访问**：服务端默认 CORS 白名单为 `http://localhost:17001,http://localhost:17000`，
  用 `127.0.0.1` 访问会被后端的 CORS 校验拒绝（403）。
- 令牌有效期 2 小时（无状态 JWT，无刷新自动续期），过期后任意接口 401 会自动回到登录页。

## 构建与验证

```bash
npm run build        # tsc --noEmit 严格类型检查 + vite 生产构建
npm run smoke:ui     # 无头浏览器冒烟：登录 → 工作台 → 图片库（详情/随机命名/批量/按图源弹窗）→ 标签 → 命名词库 → 分类 → 图源（配置说明浮窗）→ 采集任务（表内滚动断言 + 运行采集 + 采集结果分区）→ 用户 → 角色（新增角色入口与编辑操作）→ 存储（模式切换与配置表单）
```

`smoke:ui` 用本机 Edge（Chromium 内核，`playwright-core` 驱动，默认 `C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe`，
可用 `EDGE_PATH` 覆盖）跑真实页面，截图输出到 `.smoke/`（已忽略提交），若浏览器控制台有 error 则退出码为 1。
需要先启动服务端与 `npm run dev`，并设置 `ADMIN_EMAIL` / `ADMIN_PASSWORD`（`ADMIN_WEB_URL` 可选，默认 `http://localhost:17000`）。

## 目录结构

```
src/
├─ pages/                 # 按业务域分目录，与 modules 对应
│  ├─ dashboard/          # 工作台（概览）
│  ├─ login/              # 登录页
│  ├─ content/            # 图片库（ImagesPage）、分类管理、标签管理、命名词库（TitleLexiconPage）
│  ├─ ingest/             # 图源管理、采集批次、条目抽屉、配置模板与字段说明
│  └─ system/             # 用户管理、角色管理、存储管理
├─ hooks/                 # useTableScrollY（测量容器 → Table scroll.y）
├─ components/            # BrandMark、PageHeader
├─ services/              # http（令牌/解包/错误归一）、auth、sources、ingest、categories、images、tags、titleLexicon、users、storage、api-types（生成）
├─ layouts/               # AdminLayout：按 permissions 过滤的侧栏菜单 + 顶栏用户信息 + 退出登录
├─ routes/                # RequireAdmin 路由守卫（令牌 + admin 角色）
├─ shared/                # 时间格式化、错误消息、类名短写等纯函数
├─ app/                   # QueryClient、antd 主题令牌（theme.ts）、全局样式
├─ App.tsx                # 路由表
└─ main.tsx               # Provider 装配（ConfigProvider / AntdApp / QueryClient / Router）
```

## 约束

- 类型从 `contracts/openapi.yaml` 生成，禁止手写 interface 描述后端结构
- 服务端状态用 TanStack Query，全局 store 只放 UI 状态（当前只有登录令牌在 localStorage）
- 页面文案与报错直接展示服务端 `message`，不在前端改写业务判断
- 401 统一清令牌并回登录页；403 权限不足展示页面级 403 或接口 message；4xx 查询不重试，网络抖动最多重试 1 次
- 每个页面完成后跑一次 `web-design-guidelines` 审查，问题清零再合并

## 后续页面（依赖后端接口就绪）

当前菜单 12 项均可按角色权限动态显隐（后端 RBAC 权限点裁决，前端菜单/路由守卫只做体验优化），无死链。后续按阶段完善见方案文档「管理端能力分阶段完善计划」：按钮级权限隐藏、审核流水 `cms_review_logs`、采集失败重跑与进度日志、专题编排（`collection`）、AI 生图任务（`generate` 图源）、移动端管理适配。
