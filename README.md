# Wallora

CC0 艺术 / 天文 / 极简壁纸平台。后端为 Spring Boot 多模块工程，图片派生由 Node worker 承担，
客户端为 Flutter 安卓端 + React PC 端与后台管理端。

**唯一开发依据**：`docs/壁纸应用-产品与开发方案.md`（版本号写在该文件第 3 行）。
影响架构的决策先补 `docs/architecture/` 下的 ADR，再改代码。

## 工程坐标

```xml
<groupId>com.cycads.app</groupId>
<artifactId>wallora</artifactId>
<version>1.0.0-SNAPSHOT</version>
```

根 POM **不继承** `spring-boot-starter-parent`，改为导入 `spring-boot-dependencies` BOM
（`4.2.0`）获得依赖版本；插件版本在 `pluginManagement` 中自行锁定。

## 目录：应用与模块分离

```
wallora/
├─ apps/                    # 可独立构建、独立部署的应用
│  ├─ server/               # Spring Boot 启动装配（配置、接口、Flyway 迁移）
│  ├─ admin-web/            # 后台管理端 React + Ant Design Pro
│  ├─ portal-web/           # PC 用户端 React + Vite
│  └─ mobile/               # 安卓端 Flutter
├─ modules/                 # 后端业务模块，一个模块一个限界上下文
│  ├─ wallora-common/       # 统一响应、错误码、异常基类
│  ├─ wallora-storage/      # 存储抽象（本地磁盘 / S3 兼容 R2·MinIO·OSS 实现 + 迁移同步）
│  ├─ wallora-account/      # 账号与设备
│  ├─ wallora-content/      # 图片、分类、标签、专题
│  ├─ wallora-ingest/       # 采集适配器：spi/model/config/adapter.{api,site,directory}/support 分层
│  ├─ wallora-pipeline/     # 入库编排、批次/条目状态机、MapStruct 映射
│  └─ wallora-quota/        # 配额与权益判定
├─ contracts/               # OpenAPI 与前端类型生成
├─ deploy/                  # compose / proxy / scripts
├─ data/                    # 首版本地图片存储，不入 Git
├─ docs/                    # 方案、API、数据库、运维、ADR
└─ tools/                   # 一次性验证脚本，不参与构建
```

**依赖方向（构建期由 ArchUnit 强制）**：

```
apps/server ──> wallora-pipeline ──> wallora-ingest
                    │                wallora-content
                    │                wallora-storage
                    └──────────────> wallora-common
apps/server ──> wallora-account / wallora-quota / wallora-content / wallora-storage / wallora-ingest
```

- 下层模块不得反向依赖 `wallora-pipeline`；`ingest` 不得依赖 content / account / quota / storage
- 跨模块需要数据时走对方暴露的服务或 DTO，不直接注入对方仓储
- 映射（`NormalizedItem → ImageDraft`）走 MapStruct `ImageDraftMapper`，不手写逐字段拷贝
- 实体只用 Lombok `@Getter` + `@NoArgsConstructor(PROTECTED)`，状态变更走领域方法，不开放 setter
- 单方法不超过 50 行；构建使用 Lombok 1.18.48 + MapStruct 1.6.3（注解处理器顺序：Lombok → binding → MapStruct）
- 声明式适配器配置：YAML 按 `wallora.ingest.sites` / `apis` 直接绑定（`DeclarativeSources`）；库内 `sources.config` 用 kebab-case 同构键名，严格解析（未知键报错）
- 认证配置：`wallora.auth.*`；`WALLORA_AUTH_SECRET` 在 prod 必须 ≥32 位随机串，开发默认占位值会告警；管理员引导与令牌有效期均为配置项，不写死在代码里

## 环境要求

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17（LTS） | Spring Boot 4.x 保留 Java 17 基线 |
| Maven | 3.9+ | 多模块构建 |
| Node | 22 LTS | image-worker 与前端 |
| Docker | 任意近版 | 本地 PG + Redis |

## 快速开始

```bash
# 1. 依赖服务（PG 端口刻意避开本机已装的 5432）
docker compose -f deploy/compose/docker-compose.yml up -d

# 2. 配置
cp .env.example .env

# 3. 构建 + 启动（Flyway 自动建表）
mvn -B -DskipTests install
cd apps/server && mvn spring-boot:run

# 4. 装配自检
curl http://localhost:8080/api/v1/ping

# 5. 管理端前端（另开终端，访问 http://localhost:8000，不要用 127.0.0.1 以免被 CORS 拒绝）
cd apps/admin-web && npm install && npm run gen:api && npm run dev

# 6. 用户端前端（另开终端，访问 http://localhost:5173）
#    先按下方「本地演示素材」注入图片，或自行走审核上架
cd apps/portal-web && npm install && npm run gen:api && npm run dev
```

> 需要调用管理端接口时，在 `.env` 中设置 `WALLORA_ADMIN_EMAIL` 与 `WALLORA_ADMIN_PASSWORD` 后重启，首次启动会创建 admin 账号；
> 再通过 `POST /api/v1/auth/login` 获取令牌，其余见 `docs/api/auth.md`。
>
> **本地演示素材**：启动服务端时加 `WALLORA_SEED_LOCAL_ENABLED=true`，`LocalSeedRunner` 会把 `data/seed/ai`
> 中从本地 `AI.zip` 挑选并压缩的 69 张测试图导入为上架公开图片（来源 `local-ai`，幂等、默认关闭、生产禁用）。
> 详见 `apps/portal-web/README.md`。注意 `data/` 已忽略提交，素材文件不会进版本库。

## 数据持久化与上云

- 本地 PostgreSQL / Redis 由 `deploy/compose/docker-compose.yml` 启动，数据落在具名卷 `pgdata` / `redisdata`：
  `docker compose restart`、重新 `up -d`（重建容器）都不会丢数据；`docker compose down` 保留卷；
  **只有 `docker compose down -v` 会删除卷并清空数据库**。
- 图片原图与 raw 默认存本地磁盘 `WALLORA_STORAGE_ROOT`（`data/`），同样需要持久化；上云可改存对象存储
  （env `WALLORA_STORAGE_PROVIDER=s3`，或在管理端「存储管理」在线切到 R2/MinIO/OSS 并把本地文件幂等同步上去）。
- 上云部署要点：
  1. 数据库用云托管 PostgreSQL（或独立 PG + 持久磁盘），注入 `WALLORA_DB_URL` / `WALLORA_DB_USER` / `WALLORA_DB_PASSWORD`；
  2. 迁移数据：本地 `pg_dump -h localhost -p 5433 -U wallora wallora > wallora.sql`，云端 `psql` 导入；空库启动时 Flyway 会自动建表（V1–V10）；
  3. 生产必填：`WALLORA_AUTH_SECRET`（≥32 位随机串）、`WALLORA_SIGN_SECRET`、`WALLORA_CORS_ORIGINS`、管理员引导账号；生产禁用 `WALLORA_SEED_LOCAL_ENABLED`；
  4. 服务端进程本身无状态，持久数据只有「数据库 + 对象存储」；多副本部署时定时采集调度（`wallora.ingest.schedule.enabled`）只开一个实例或外部触发；
  5. 对云数据库定期做快照或 `pg_dump` 备份；本地磁盘存储模式必须挂持久卷，否则容器重建会丢失图片文件。

## 当前进度

- 方案 v1.4.33 定稿；采集架构为「一条管道 + 五类适配器」
- 多模块（9 个）全量构建通过（Spring Boot 4.2.0 + JDK 17）；`mvn -B test` **315 个测试**（308 执行 + 7 个默认跳过的真实接口/真实库测试），全部通过
- **真实库冒烟已通过**（2026-12-15）：Docker compose（PG 16 → 5433、Redis 7 → 6379）启动后，
  Flyway 应用 V1 迁移建出 22 张业务表，Hibernate `ddl-auto=validate` 通过，`/actuator/health` 为 UP
- **真实入库已验证**：`IngestPipeline` 跑 Cleveland `landscape` 落库 1 张（1536×1931，`pending_review` / `public`），
  第二条因比例 0.77 < 0.85 被 verify 拒绝（符合门槛规则）；重跑幂等（`stored=0, skipped=1`）
- 基础设施：统一错误码带 HTTP 状态、请求 ID 过滤器、CORS 显式来源、优雅停机、Actuator 探针、prod 结构化日志、存储密钥与 JWT 密钥启动校验
- 账号与鉴权（`wallora-account` + Spring Security）：**标准安全栈**——`spring-boot-starter-security` 无状态过滤链（`SecurityConfig` 统一裁决 `/api/admin/**` 需 `ROLE_ADMIN`，401/403 返回统一 JSON；`JwtAuthFilter` 只做令牌认证并桥接 `AuthContext`）、`nimbus-jose-jwt` 签发/校验 HS256 JWT（access 2h / refresh 30d / 游客 7d）、Spring Security Crypto + `bcprov-jdk18on` 的 **Argon2id** 密码哈希（存量 BCrypt 仍可登录并自动升级，Flyway V4 放宽 `password_hash`）；游客设备登记、邮箱或手机号注册登录、刷新令牌、当前身份、注销（软停用）；`AdminBootstrap` 由 `WALLORA_ADMIN_EMAIL` / `WALLORA_ADMIN_PASSWORD` 首次启动引导创建 admin；公开接口失效令牌按匿名处理；CORS 以 `CorsConfigurationSource` Bean 供 Security 与 MVC 共用；接口见 `docs/api/auth.md`
- 内容域：`Image.create` 唯一构造入口、`publish/reject/disable` 状态受控、`visibility` 私有归档硬闸门；
  枚举以**小写**入库（`ImageStatusConverter` / `ImageVisibilityConverter` / `IngestStageConverter`），与数据库默认值、check 约束、原生 SQL 一致
- 采集适配器：API 型三家 `ClevelandAdapter` / `NasaAdapter` / `MetAdapter`（真实接口冒烟通过）；声明式 API（`ApiProfile`：method / url / params / headers / body / 分页 / 字段路径 / 许可闸门）覆盖常规 JSON 接口；站点型为声明式 `SiteProfile`（HTML 选择器 + robots 守卫）；目录型为声明式 `DirectoryProfile`（本地路径扫描、幂等去重、自动上架可选）
- 配置双来源：YAML（`wallora.ingest.sites` / `apis`）与数据库 `sources.config`（kebab-case 同构）；优先级 库内配置 > YAML > 代码 Bean；库内配置经管理接口写入后 `reload()` 热刷新，无效行跳过并回退默认定义，密钥只写 `${ENV}`
- 入库管道（`wallora-pipeline`）：`IngestPipeline` 打通 discover → acquire → normalize → verify → 存原图与 raw → 落库；
  维护 `ingest_batches` / `ingest_items` 状态机，幂等跳过与失败重试；实现 ingest 的 `AdapterDefinitionProvider` 端口读取库内图源
- 定时增量采集（`IngestScheduler`）：声明式图源写 `sync: {query, limit, enabled}` 即参与调度；全局 `fixedDelay` 轮询（默认 1800s、首轮延迟 60s，`WALLORA_INGEST_SCHEDULE_ENABLED` 可关），逐图源跑批次（`trigger=schedule`），单源失败隔离、幂等依赖管道
- 管理端接口（需登录且具备对应权限点）：图源与采集见 `docs/api/admin-ingest.md`；图片库/标签/命名词库/首页主视觉见 `docs/api/admin-content.md`；用户角色/存储管理见 `docs/api/admin-system.md`：`/api/admin/sources` 图源查/增/改（api / site / directory 声明式配置，directory 为服务器本地目录扫描：相对路径幂等、manifest/子目录/配置提取元数据、支持 sync 自动扫描）；`/api/admin/ingest/runs` 手工触发采集；`/api/admin/ingest/batches`、`/batches/{id}/items` 批次、逐条日志与采集图片缩略图（`title/imageId/thumbnailUrl`）；图源停用后拒绝运行（409）
- 权限与角色（RBAC）：`sys_roles` / `sys_role_permissions` 表保存角色与权限点（14 个权限点，见 `PermissionCatalog`），管理端接口通过 `@RequirePermission` + `PermissionInterceptor` 实时校验（未声明权限点默认 403）；`/api/v1/auth/me` 返回 `permissions` 供前端动态过滤菜单与页面；支持自定义角色 CRUD 与用户昵称/角色/状态编辑；内置 `admin`（全部权限）/`user`（无管理端权限）不可删除、权限不可改
- 存储在线配置与切换：`storage_settings` 表保存覆盖项（未填写回落环境变量），`StorageRuntime` 合并生效配置、`StorageRouter` 按 provider 动态委派 local/s3、`S3StorageService` 按配置版本重建客户端；管理端「存储管理」可在线保存 S3 配置、探测、同步并即时切换存储模式（无需重启，切 s3 前自动探测连通性）
- 本地存储根：`WALLORA_STORAGE_ROOT=../../data`（相对 `apps/server`），key 自带 `images/`、`raw/` 前缀；`StorageService` 除本地实现外已提供 S3 兼容实现（`WALLORA_STORAGE_PROVIDER=s3`，R2/MinIO/OSS），数据库只存 key，切换后图片/下载地址自动走预签名；管理端「存储管理」可探测目标桶并把本地 `images/`、`raw/` 幂等同步上云
- 工程规范：Lombok（实体 @Getter / 服务 @RequiredArgsConstructor / @Slf4j / 记录类 @Builder）+ MapStruct（`ImageDraftMapper` 负责 NormalizedItem → ImageDraft 映射）；方法 ≤ 50 行；ArchUnit 7 条模块边界规则
- 数据模型：32 张表，按模块统一前缀——`sys_`（账号/系统：`sys_users`、`sys_roles`、`sys_role_permissions`、`sys_devices`、`sys_audit_logs`）、`cms_`（内容：`cms_images`、`cms_categories`、`cms_tags`、`cms_image_tags`、`cms_collections`、`cms_favorites`、`cms_home_hero_slots`、`cms_title_*` 等）、`ingest_`（采集：`ingest_sources`、`ingest_batches`、`ingest_items`、`ingest_check_configs`）、`quota_`（权益配额：`quota_products`、`quota_orders`、`quota_memberships`、`quota_daily_quota`）、`stat_`（统计：`stat_analytics_events`、`stat_download_logs`）、`storage_`（`storage_settings`）；V15 迁移执行 `ALTER TABLE ... RENAME`，保留数据/索引/外键/序列
- 公开内容与收藏接口（无需登录即可浏览 / 下载，收藏需登录，见 `docs/api/public-content.md`）：`GET /api/v1/images`（分类 slug + 关键词 + keyset 游标分页，只返回 `published + public`）、`GET /api/v1/images/{id}`、`GET /api/v1/categories`、`GET /api/v1/home-hero`（首页主视觉，管理端可配置）；收藏 `GET /api/v1/favorites[/ids]`、`POST/DELETE /api/v1/favorites/{imageId}`（内容域 `Favorite` 实体 + `FavoriteService`）；`StorageService` 增加签名校验与读取，`GET /files/**?exp=&sig=[&download=1]` 下发本地存储文件（HMAC 校验、403/404、附件下载头）；列表 / 详情 URL 全部由服务端现算（6 小时有效）
- 本地素材注入（`LocalSeedRunner`，`wallora.dev.seed.enabled`，默认关闭）：把 `data/seed/ai` 的本地测试图经 `Image.create + publish` 上架，按 `(source, external_id)` 幂等，供 portal-web 本地联调；生产不得开启
- 用户端前端（`apps/portal-web`，React 19 + Vite 8 + TS + TanStack Query + React Router + GSAP 3）：首页（Hero 视差 + 分类 + 最新上架无限滚动）、探索页（搜索 / 分类 / URL 状态）、大图灯箱（详情 / 下载 / 复制链接 / 收藏）、登录注册弹窗（仅收藏等账号操作触发，登录后自动续做）、我的收藏；**「幻映秀场（Mirage Stage）」** `/stage` 提供十七种展示场景——极光瀑布、拍立得墙、星河轮盘、**时空转轮**（4.png 旋转）、**百变照片墙**（5.png 圆角网格/相纸错落/爱心点阵/透视相框，顶部胶囊切换器同函数曲线）、**圆窗轮换**（7.png 大圆轮盘：拖动过 2/3 切换）、**浮游形状**（8.png 形状布局）、**函数曲线**（正弦/心形/玫瑰线/无穷环/螺旋）、**漫游画廊**（透视长廊）、**聚光胶卷**（3.png 胶卷布局：拖拽/缩放 + 缩略片选片）、魔方画廊（自动旋转、悬停暂停、点击任意一面看大图）、翻页画册（6.png 打开的硬壳书样式）、流光胶片、万花棱镜、心之引力、**胶片叠影**（docs/reference 参考：10 张左右 3D 飞入 + 规整左右交叉叠放）、**帧闪剧照**（docs/reference 参考：17 张逐张加载、由小到大放大入场带背后光晕、扇形摊开可切错落阶梯、重播从图片集换一批，带标题条/悬停发光）（每场景独立懒加载分包，GSAP + Animista 风格 CSS 关键帧，支持键盘切换与自动巡演）；分类筛选为两级（类目 → 分类，父类目聚合子分类），灯箱展示标签并可点击按标签筛选（`/explore?tag=`）；`npm run build` 通过，`npm run smoke:ui` 76 项无头浏览器检查全过、控制台零错误
- 接口契约与类型生成：`contracts/openapi.yaml` 覆盖认证、公开内容、收藏、文件与管理端接口；`apps/admin-web`、`apps/portal-web` 均用 `openapi-typescript` 生成 TS 类型（`npm run gen:api`）
- 管理端前端（`apps/admin-web`，React 19 + Vite 8 + antd 6 + TanStack Query，深蓝渐变侧栏 + 顶栏面包屑/头像下拉，双栏品牌登录页，现代后台视觉）：菜单 12 项按 `permissions` 动态过滤——工作台；内容管理（**图片库**：按日期分组复选网格 + 分类/状态/可见性/图源/无标签/未分类筛选 + 详情抽屉大图预览与属性 / 标题分类编辑（标题旁「随机命名」调用后台命名接口〔默认数据库命名词库，传 imageId〕生成候选，填入后可微调再保存） / 状态操作 / 标签增删 / 规则智能推荐〔主色+标题关键词+分类〕 + 批量设为公开私有/改分类/加减标签 + 「按图源批量设置状态」弹窗 + 删除（详情抽屉「删除图片」与批量栏「危险·删除」，二次确认，物理删除并清理原图对象文件）；**分类管理**卡片式类目（默认 9 个类目 / 41 个分类）; **标签管理**受控词表 CRUD（默认 102 个词条：风格 25 / 主体 41 / 颜色 16 / 地点 20）；**命名词库**：主题卡片条 + 词条表（筛选/启停/增改删）+ 主题设置（名称/概率/启用/**关联分类**（一级类目或二级分类）/ **关联标签**（按类型分组））+ 别名 + 新增主题 + 预览取名弹窗，主题匹配顺序为「直属分类 → 父类目 → 标签加权（风格/主体 3、地点 2、颜色 1）→ 别名 → 默认主题」，词库入库即时生效，提供方可插拔〔`wallora.title-suggestion.provider`，默认 lexicon，预留第三方 API / 按图 AI〕；**首页主视觉**：门户首页首屏右侧 3 张图的人工配置〔3 个槽位 + 选图抽屉（搜索/分页/已上架筛选）+ 顺序调整/更换/移除 + 保存 + 恢复自动模式〕，未配置时自动取最新上架 3 张)；采集中心（**图源管理**、**采集任务**：4 步流程条 + 发起采集（图源/关键词/可选分类/条数）+ 采集日志表（按图源筛选、自动刷新）+ 采集结果抽屉（采集到的图片缩略图墙 + 逐条处理日志））；系统管理（**用户管理**：动态角色筛选、行内改角色/启停 + 新增用户抽屉（邮箱/手机号、密码、昵称、角色）+ 编辑抽屉；**角色管理**：角色卡片 + 新增/编辑/删除自定义角色与权限点分组勾选；**存储管理**：存储模式即时切换 + S3 配置表单 + 探测 + 同步 + 步骤说明）；采集任务（图源管理新增「配置说明」字段浮窗 / 采集批次）；系统管理（**用户管理**改角色与启停、**角色管理**能力清单、**存储管理** S3 探测/同步/切换步骤）；`npm run build` 通过，`npm run smoke:ui` 用本机 Edge 无头跑通「登录 → 工作台 → 图片库详情/随机命名/批量/按图源弹窗 → 标签 → 命名词库 → 首页主视觉 → 分类 → 图源配置说明 → 批次（表内滚动断言 + 运行采集）→ 用户 → 角色 → 存储」且控制台零错误；滚动条固定在表格/内层区域（`.admin-content` 不整体滚动）
- 分类、关键词与标签：Flyway V3 增 `categories.search_keyword` 与首版分类树（3 个一级类目 + 6 个二级分类）；公开 `/api/v1/categories` 返回树且父级聚合计数；`/api/v1/images?category=<父级>` 含子分类图片、`?tag=<标签名>` 过滤；`/api/v1/tags` 返回标签与上架计数，图片详情返回 `cms_tags`；`POST /api/admin/ingest/runs` 支持 `categorySlug`（未传 query 时取分类 `searchKeyword`，入库回填 `category_id`）；`/api/admin/categories` 增改查（仅支持两级，slug 唯一、检索词 ≤128）；Unsplash / Pixabay 声明式 API 图源已写入本地库（`redistributable=false` → 入库即 PRIVATE，仅内部留存）；Pexels 官方 API 图源等待 API Key；Pexels / StockSnap 页面实测被 Cloudflare 403 拦截，不做 HTML 抓取

未完成：

- 审核队列（管理端通过 / 驳回 / 下架页面与 `cms_review_logs` 接口）
- 下载配额扣减与 `stat_download_logs`、`/files/**` 防盗链细化（当前为本地 HMAC 签名）
- worker 派生管线（裁切/WebP/AVIF/EXIF 清洗）、CLIP 自动打标与标签归类、专题页
- `mobile` 安卓端、管理端后续页面（审核流水 `cms_review_logs`、专题编排、AI 生图任务与 `generate` 生成型图源）、CLIP 自动打标与 worker 派生图管线

## 合规底线

- 内容源仅限 CC0 / 公有领域、自有 AI 生成、UGC（带授权协议）、商业采购授权
- **不接入** Unsplash / Pexels / Pixabay 做壁纸再分发，条款明确禁止该应用形态；管理端可将三者配成受限图源用于内部留存/参考（`redistributable=false`，入库即 `PRIVATE`，不会进入公开分发）
- 每张图入库必须留许可快照与 `provenance`，这是遭遇投诉时的唯一举证材料

## 图片分类

| 一级分类 | 二级子分类 |
|---|---|
| ACG 数字美术 | 二次元插画、动漫立绘、同人作品、漫画条漫、游戏 CG、概念原画、次世代 3D 角色、虚拟数字人、Cosplay、Q 版卡通、AI 角色生成图、幻想生物、机甲科幻角色、壁纸头像 |

### 完整合并后的全表（md）
| 一级分类 | 二级子分类 |
|---|---|
| 自然风光 | 山川、湖泊海洋、森林植被、天空云彩、沙漠戈壁、湿地草原、雪景冰川、日出日落、夜景星空、地质岩石 |
| 城市建筑 | 城市街景、现代高楼、古建筑、地标景点、室内空间、店铺商铺、桥梁道路、车站机场、园林庭院、工业厂区 |
| 人物人像 | 单人肖像、多人合影、商务职场、学生青年、老人孩童、运动人像、民族服饰、生活日常、时尚写真美女、剪影人像 |
| ACG 数字美术 | 二次元插画、动漫立绘、同人作品、漫画条漫、游戏 CG、概念原画、次世代 3D 角色、虚拟数字人、Cosplay、Q 版卡通、AI 角色生成图、幻想生物、机甲科幻角色、壁纸头像 |
| 美食饮品 | 中餐、西餐、烘焙甜品、水果生鲜、蔬菜食材、茶饮咖啡、酒水、小吃快餐、餐桌摆盘、食材特写 |
| 动植物 | 宠物猫狗、野生动物、鸟类、水族、昆虫、花卉、绿植、古树、农作物、菌类 |
| 商务办公 | 电脑设备、文档报表、会议场景、数据图表、金融货币、办公文具、团队协作、产品 mockup |
| 科技数码 | 手机、电脑、服务器硬件、芯片、网络设备、AI 科技、电路板、VR/AR、通讯设备 |
| 艺术设计 | 油画国画、素描速写、版画、书法篆刻、插画手绘、3D 渲染、雕塑、纹样图案、抽象艺术、国风素材 |
| 节日时令 | 春节、中秋、圣诞、情人节、端午、国庆、万圣节、四季背景、节气素材 |
| 纹理背景 | 木质纹理、石材、布料、金属、纸张、渐变纯色、噪点质感、墙纸、虚化背景 |
| 交通工具 | 汽车、高铁火车、飞机、轮船、自行车、摩托车、轨道交通、工程机械 |
| 运动健康 | 球类运动、健身瑜伽、户外徒步、水上运动、田径、医疗健康、医疗器械、健身器材 |
| 生活居家 | 家具软装、家居收纳、厨房用品、服饰穿搭、美妆护肤、玩具、母婴用品 |
| 标识符号 | 国旗徽章、图标 icon、箭头符号、数字字母、边框气泡、水印装饰、地图 |
| 产品静物 | 小家电、文创礼品、包装礼盒、首饰饰品、工具五金、仪器设备 |
| 历史档案 | 老照片、古籍插图、复古海报、历史地图、老物件文物 |
| 抽象创意 | 几何图形、流体渐变、光效粒子、赛博、梦幻氛围、极简留白 |
| 教育知识 | 课本插图、实验器材、生物标本、天文图、地理示意图、思维导图 |
| 行业专项 | 农业农林、化工能源、物流仓储、建筑施工、警务政务、医疗科研 |


## 参考网站

### 图片资源

#### 通用宽松图库（优先）
- Unsplash：[https://unsplash.com/](https://unsplash.com/)
- Pexels：[https://www.pexels.com/](https://www.pexels.com/)
- Pixabay：[https://pixabay.com/](https://pixabay.com/)
- StockSnap：[https://stocksnap.io/](https://stocksnap.io/)
- ISO Republic：[https://isorepublic.com/](https://isorepublic.com/)
- Picjumbo：[https://picjumbo.com/](https://picjumbo.com/)

#### 公版 / 文博开放资源
- Wikimedia Commons：[https://commons.wikimedia.org/](https://commons.wikimedia.org/)
- 美国国会图书馆：[https://www.loc.gov/free-to-use/](https://www.loc.gov/free-to-use/)
- 大都会博物馆 Open Access：[https://www.metmuseum.org/hubs/open-access](https://www.metmuseum.org/hubs/open-access)
- Smithsonian：[https://www.si.edu/openaccess](https://www.si.edu/openaccess)
- Europeana：[https://www.europeana.eu/](https://www.europeana.eu/)
- Internet Archive：[https://archive.org/](https://archive.org/)

#### CC 协议检索 & 社区（注意署名要求）
- Openverse（原 CC Search）：[https://wordpress.org/openverse/](https://wordpress.org/openverse/)
- Flickr：[https://www.flickr.com/](https://www.flickr.com/)

#### 矢量、图标专项
- PublicDomainVectors：[https://publicdomainvectors.org/](https://publicdomainvectors.org/)
- SVG Silh：[https://svgsilh.com/](https://svgsilh.com/)
- Noun Project：[https://thenounproject.com/](https://thenounproject.com/)（部分需署名）
- Vecteezy：[https://www.vecteezy.com/](https://www.vecteezy.com/)（免费分区）

#### 国内站点（免费专区，商用权限看页面协议）
- 摄图网：[https://699pic.com/](https://699pic.com/)
- 千图网：[https://www.58pic.com/](https://www.58pic.com/)
- Pixso 资源社区：[https://pixso.cn/community](https://pixso.cn/community)
- 爱给网：[https://www.aigei.com/](https://www.aigei.com/)

---

### 类似网站

[IMG-HUB](https://www.img-hub.com/zh)

