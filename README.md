# Wallora

CC0 艺术 / 天文 / 极简壁纸平台。后端为 Spring Boot 4.2 多模块工程（JDK 17），管理端与用户端为 React Web，安卓端为 Flutter（Android MVP 第一版）。

**文档入口**：

- [文档中心 `docs/README.md`](./docs/README.md) —— 阅读顺序与文档地图
- [产品与开发方案](./docs/product/plan.md) —— 唯一开发依据（v1.4.47）
- [架构总览](./docs/architecture/overview.md) —— 架构图、模块依赖、部署拓扑、ER 图
- [核心流程图](./docs/architecture/flows.md) —— 鉴权、采集入库、标题命名、存储切换、图片删除、前台访问
- [Chrome 图片采集扩展](./apps/chrome-extension/README.md) —— 网页选图推送 Wallora 的浏览器扩展（设置、扫描筛选、站点规则与限制）
- [ADR-009：统一 Web 采集 / 预设 / Push / 元信息](./docs/architecture/ADR-009-unified-web-ingest-presets-push-and-metadata.md)
- [变更记录](./docs/CHANGELOG.md)

影响架构、数据模型、授权边界的改动，先补 `docs/architecture/ADR-*.md` 再改代码。

## 架构一览

```mermaid
flowchart LR
  P["用户端 portal-web<br/>React 19 · :17001"] --> API
  A["管理端 admin-web<br/>React 19 + antd 6 · :17000"] --> API
  EXT["Chrome 图片采集扩展<br/>apps/chrome-extension · 侧边栏/浮动面板"] -->|"POST /api/admin/push"| API
  subgraph Server["apps/server · Spring Boot 4.2 · :17080"]
    API["REST 接口<br/>/api/v1/** · /api/admin/** · /files/**"] --> SEC["Spring Security<br/>JWT + RBAC 权限拦截"] --> BIZ["业务模块<br/>account · content · pipeline · ingest · storage · quota · common"]
  end
  BIZ --> DB[("PostgreSQL<br/>:5432")]
  BIZ --> OBJ["对象存储<br/>本地 data/ 或 S3 兼容 R2/OSS/COS/MinIO"]
  BIZ --> SRC["上游图源<br/>Cleveland / NASA / Met<br/>声明式 API / 站点 / 目录 / 单文件预设"]
```

> 更详细的模块依赖、单机部署拓扑、数据模型 ER 见图表版 [架构总览](./docs/architecture/overview.md)；核心流程见 [流程图](./docs/architecture/flows.md)。

## 工程坐标

```xml
<groupId>com.cycads.app</groupId>
<artifactId>wallora</artifactId>
<version>1.0.0-SNAPSHOT</version>
```

根 POM 不继承 `spring-boot-starter-parent`，改为导入 `spring-boot-dependencies` BOM（`4.2.0`）；插件版本在 `pluginManagement` 中锁定。

## 目录：应用与模块分离

```
wallora/
├─ apps/                    # 可独立构建、独立部署的应用
│  ├─ server/               # Spring Boot 启动装配（配置、接口、Flyway 迁移）
│  ├─ admin-web/            # 后台管理端 React + Ant Design Pro
│  ├─ portal-web/           # PC 用户端 React + Vite
│  ├─ chrome-extension/     # Chrome MV3 图片采集扩展（侧边栏/浮动面板，选图推送 Wallora）
│  └─ mobile/               # 安卓端 Flutter（Android MVP，`flutter analyze/test/build apk` 通过）
├─ modules/                 # 后端业务模块，一个模块一个限界上下文
│  ├─ wallora-common/       # 统一响应、错误码、异常基类
│  ├─ wallora-storage/      # 存储抽象（本地磁盘 / S3 兼容 + 在线切换与同步）
│  ├─ wallora-account/      # 账号、设备、JWT、RBAC
│  ├─ wallora-content/      # 图片、分类、标签、合集、收藏、标题词库
│  ├─ wallora-ingest/       # 采集适配器（api / site / directory 声明式预设 + push 收件箱适配器 + 元信息提取）
│  ├─ wallora-pipeline/     # 入库编排、并行工作池、派生图（WebP/AVIF 解码）、Push 队列、批次/条目状态机、校验组件链、MapStruct
│  └─ wallora-quota/        # 配额与权益判定
├─ contracts/               # OpenAPI 与前端类型生成
├─ deploy/                  # compose / 部署配置
├─ data/                    # 本地图片存储与种子素材，不入 Git
├─ docs/                    # 文档中心（product / architecture / api）
├─ tools/                   # 一次性验证脚本，不参与构建
└─ USERS.md                 # 本地账号备忘（未入库）
```

**依赖方向（构建期由 ArchUnit 强制）**：

```
apps/server ──> wallora-pipeline ──> wallora-ingest
                    │                wallora-content
                    │                wallora-storage
                    └──────────────> wallora-common
apps/server ──> wallora-account / wallora-quota / wallora-content / wallora-storage / wallora-ingest
```

- 下层模块不得反向依赖 `wallora-pipeline`；`ingest` 不得依赖 `content` / `account` / `quota` / `storage`
- 跨模块只通过对方暴露的服务或 DTO，不直接注入对方仓储；实体不出模块边界
- 映射走 MapStruct（`ImageDraftMapper`），不手写逐字段拷贝
- 实体只用 Lombok `@Getter` + `@NoArgsConstructor(PROTECTED)`，状态变更走领域方法
- 单方法不超过 50 行；枚举以小写入库（`ImageStatusConverter` 等）
- 声明式适配器配置：YAML（`wallora.ingest.sites` / `apis`）与库内 `ingest_sources.config` 同构，优先级「库内 > YAML > 代码 Bean」

## 环境要求

| 组件       | 版本                       | 说明                                                                              |
| ---------- | -------------------------- | --------------------------------------------------------------------------------- |
| JDK        | 17（LTS）                  | Spring Boot 4.x 基线                                                              |
| Maven      | 3.9+                       | 多模块构建                                                                        |
| Node       | 22 LTS                     | 管理端 / 用户端                                                                   |
| PostgreSQL | 12+（本机）或 16（Docker） | 默认连接本机 `localhost:5432`                                                     |
| FFmpeg     | 可选                       | 仅 AVIF 源图生成派生图时需要（WebP 已内置）；可用 `WALLORA_IMAGE_FFMPEG` 指定路径 |
| Docker     | 可选                       | 仅在使用 compose 起 PG（5433）/ Redis（6379）时需要                               |

## 快速开始

```bash
# 1. 数据库（二选一）
#    A) 本机 PostgreSQL（默认）：在 localhost:5432 准备库 wallora、用户 wallora/wallora
#    B) Docker compose：PG 映射到 5433、Redis 6379；需把 .env 的 WALLORA_DB_URL 改成 5433
# docker compose -f deploy/compose/docker-compose.yml up -d

# 2. 配置
cp .env.example .env

# 3. 构建 + 启动（Flyway 自动建表 / 迁移 V1–V25）
mvn -B -DskipTests install
cd apps/server && mvn spring-boot:run

# 4. 装配自检
curl http://localhost:17080/api/v1/ping

# 5. 管理端前端（另开终端，访问 http://localhost:17000，不要用 127.0.0.1 以免被 CORS 拒绝）
cd apps/admin-web && npm install && npm run gen:api && npm run dev

# 6. 用户端前端（另开终端，访问 http://localhost:17001）
cd apps/portal-web && npm install && npm run gen:api && npm run dev
```

> 需要调用管理端接口时，在 `.env` 中设置 `WALLORA_ADMIN_EMAIL` 与 `WALLORA_ADMIN_PASSWORD` 后重启，首次启动会创建 admin 账号；再通过 `POST /api/v1/auth/login` 获取令牌，见 `docs/api/auth.md`。
>
> **本地演示素材**：启动服务端时加 `WALLORA_SEED_LOCAL_ENABLED=true` 与 `WALLORA_SEED_LOCAL_DIR=...`，`LocalSeedRunner` 会把本地种子图导入为上架公开图片（来源 `local-ai`，幂等、默认关闭、生产禁用）。`data/` 已忽略提交。

## 数据持久化与上云

- 服务端进程无状态，持久数据只有「**PostgreSQL + 对象存储**」；图片原图与 raw 默认存 `WALLORA_STORAGE_ROOT`（`data/`），也可改用 S3 兼容对象存储（env `WALLORA_STORAGE_PROVIDER=s3`，或在管理端「存储管理」在线切到 R2/OSS/COS/MinIO 并幂等同步本地文件）。Push 通道 bytes 模式暂存文件位于存储根下的 `push/staging/{sha256}`，处理成功后自动清理。
- 当前开发环境：本机 PostgreSQL 12（`localhost:5432`），由 Docker PG 16（5433）迁移而来，`pg_dump` 导入后 33 张表行数校验一致；Redis 改为本机常驻（应用暂未使用）。如使用 compose，数据落在具名卷 `pgdata` / `redisdata`，只有 `docker compose down -v` 会清空。
- 上云部署要点：
  1. 数据库用云托管 PostgreSQL（或独立 PG + 持久磁盘），注入 `WALLORA_DB_URL` / `WALLORA_DB_USER` / `WALLORA_DB_PASSWORD`；
  2. 迁移数据：`pg_dump -h localhost -p 5432 -U wallora wallora > wallora.sql`，云端 `psql` 导入；空库启动时 Flyway 自动建表（V1–V25）；
  3. 生产必填：`WALLORA_AUTH_SECRET`（≥32 位随机串）、`WALLORA_SIGN_SECRET`、`WALLORA_CORS_ORIGINS`、管理员引导账号；生产禁用 `WALLORA_SEED_LOCAL_ENABLED`；AVIF 派生图另需安装 `ffmpeg` 或设置 `WALLORA_IMAGE_FFMPEG`；
  4. 多副本部署时定时采集调度（`wallora.ingest.schedule.enabled`）只开一个实例或外部触发；
  5. 数据库定期快照或 `pg_dump` 备份；本地磁盘存储模式必须挂持久卷。

## 当前进度

- 阶段 1 主体已落地：服务端 + 管理端 + 用户端（本地联调通过），`mvn test` 315 项通过（含 ArchUnit），两端 `build` 通过，Playwright UI 冒烟通过（用户端 76 项、零控制台错误）
- 数据库：Flyway **V1–V25**，按模块前缀 `sys_` / `cms_` / `stat_` / `quota_` / `ingest_` / `storage_settings`
- 管理系统 12 项菜单（工作台、图片库、分类、标签、命名词库、首屏精选、图源、采集任务、校验组件、用户、角色、存储）；用户端含首页、探索、灯箱、收藏、登录注册与幻映秀场 17 幕
- 采集扩展（ADR-009）：图源官网维护、单文件预设、图片元信息落库、Push 收件箱与 `chrome-push` 适配器；Chrome 扩展（`apps/chrome-extension`，0.5.10）支持侧边栏/浮动面板、顶部功能说明悬浮层、长页自动分段滚动扫描与「继续」接续、「从此处扫」手动滚动下扫、尺寸/类型/布局/网址筛选、本地下载、批量推送及推送后自动清理成功项勾选
- 派生图：入库后后台生成 `thumb`（960）/ `blur`（20），支持 WebP（纯 Java）与 AVIF（`ffmpeg` 回退）源图解码，历史缺图可调用 `POST /api/admin/images/derivatives/backfill` 补齐
- 安卓端（`apps/mobile`，Flutter 3.50）：Android MVP 已落地——瀑布流与分类/小类筛选、分类页、搜索、详情与全屏查看器、收藏、登录注册、游客态、保存相册、设壁纸；个人中心头像、设置页（跟随系统 / 亮色 / 暗色、纯色 / 渐变 / 图片背景、悬浮导航、缓存清理、服务端地址、应用内检查更新）；默认全屏悬浮毛玻璃导航；`flutter analyze` 零问题、`flutter test` 26 项通过、0.1.5+6 Debug APK 已发布更新清单并真机验证；`RemoteImage` 使用磁盘缓存字节 + `Image.memory`，修复真机模糊占位不消退的问题
- 端口与局域网入口：后端 `17080`、管理端 dev `17000`、用户端 dev `17001`；统一走 nginx 80 端口按项目前缀映射 `/wallora/` → `17080`（备用网关 `17088`，见 [移动端联调指南](./docs/development/mobile-debugging.md)）
- 详细状态与未完成项见 [文档中心「当前状态」](./docs/README.md#当前状态2026-12-22)

## 合规底线

- 内容源仅限 CC0 / 公有领域、自有 AI 生成、UGC（带授权）、商业采购授权
- **不接入** Unsplash / Pexels / Pixabay 做壁纸再分发；管理端可将其配为受限图源（`redistributable=false`，入库即 `PRIVATE`，不进入公开分发）
- 每张图入库必须留许可快照与 `provenance`

## 分类与参考资料

- 分类树（9 类目 · 41 分类）与标签词表（102 个）：[`docs/product/categories.md`](./docs/product/categories.md)
- 素材来源与参考站点：[`docs/product/reference-sites.md`](./docs/product/reference-sites.md)
