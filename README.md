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
│  ├─ wallora-storage/      # 存储抽象（本地实现 / 预留 OSS）
│  ├─ wallora-account/      # 账号与设备
│  ├─ wallora-content/      # 图片、分类、标签、专题
│  ├─ wallora-ingest/       # 五类适配器 SPI（API 三家 + 站点配置驱动）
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
```

> 需要调用管理端接口时，在 `.env` 中设置 `WALLORA_ADMIN_EMAIL` 与 `WALLORA_ADMIN_PASSWORD` 后重启，首次启动会创建 admin 账号；
> 再通过 `POST /api/v1/auth/login` 获取令牌，其余见 `docs/api/auth.md`。

## 当前进度

- 方案 v1.4.15 定稿；采集架构为「一条管道 + 五类适配器」
- 多模块（9 个）全量构建通过（Spring Boot 4.2.0 + JDK 17）；`mvn -B test` **129 个测试**（123 执行 + 6 个默认跳过的真实接口/真实库测试）
- **真实库冒烟已通过**（2026-12-15）：Docker compose（PG 16 → 5433、Redis 7 → 6379）启动后，
  Flyway 应用 V1 迁移建出 22 张业务表，Hibernate `ddl-auto=validate` 通过，`/actuator/health` 为 UP
- **真实入库已验证**：`IngestPipeline` 跑 Cleveland `landscape` 落库 1 张（1536×1931，`pending_review` / `public`），
  第二条因比例 0.77 < 0.85 被 verify 拒绝（符合门槛规则）；重跑幂等（`stored=0, skipped=1`）
- 基础设施：统一错误码带 HTTP 状态、请求 ID 过滤器、CORS 显式来源、优雅停机、Actuator 探针、prod 结构化日志、存储密钥与 JWT 密钥启动校验
- 账号与鉴权（`wallora-account` + `JwtAuthFilter`）：自实现 HS256 JWT（access 2h / refresh 30d / 游客 7d）；游客设备登记、邮箱或手机号 + 密码注册登录（BCrypt）、刷新令牌、当前身份、注销（软停用）；`AdminBootstrap` 由 `WALLORA_ADMIN_EMAIL` / `WALLORA_ADMIN_PASSWORD` 首次启动引导创建 admin；`/api/admin/**` 强制 admin（401/403），公开接口失效令牌按匿名处理；Flyway V2 增 `users.password_hash`、`devices(user_id)` 索引；接口见 `docs/api/auth.md`
- 内容域：`Image.create` 唯一构造入口、`publish/reject/disable` 状态受控、`visibility` 私有归档硬闸门；
  枚举以**小写**入库（`ImageStatusConverter` / `ImageVisibilityConverter` / `IngestStageConverter`），与数据库默认值、check 约束、原生 SQL 一致
- 采集适配器：API 型三家 `ClevelandAdapter` / `NasaAdapter` / `MetAdapter`（真实接口冒烟通过）；声明式 API（`ApiProfile`：method / url / params / headers / body / 分页 / 字段路径 / 许可闸门）覆盖常规 JSON 接口；站点型为声明式 `SiteProfile`（HTML 选择器 + robots 守卫）
- 配置双来源：YAML（`wallora.ingest.sites` / `apis`）与数据库 `sources.config`（kebab-case 同构）；优先级 库内配置 > YAML > 代码 Bean；库内配置经管理接口写入后 `reload()` 热刷新，无效行跳过并回退默认定义，密钥只写 `${ENV}`
- 入库管道（`wallora-pipeline`）：`IngestPipeline` 打通 discover → acquire → normalize → verify → 存原图与 raw → 落库；
  维护 `ingest_batches` / `ingest_items` 状态机，幂等跳过与失败重试；实现 ingest 的 `AdapterDefinitionProvider` 端口读取库内图源
- 定时增量采集（`IngestScheduler`）：声明式图源写 `sync: {query, limit, enabled}` 即参与调度；全局 `fixedDelay` 轮询（默认 1800s、首轮延迟 60s，`WALLORA_INGEST_SCHEDULE_ENABLED` 可关），逐图源跑批次（`trigger=schedule`），单源失败隔离、幂等依赖管道
- 管理端接口（需管理员令牌，见 `docs/api/admin-ingest.md`）：`/api/admin/sources` 图源查/增/改（api / site 声明式配置）；`/api/admin/ingest/runs` 手工触发采集；`/api/admin/ingest/batches`、`/batches/{id}/items` 批次与逐条状态；图源停用后拒绝运行（409）
- 本地存储根：`WALLORA_STORAGE_ROOT=../../data`（相对 `apps/server`），key 自带 `images/`、`raw/` 前缀
- 工程规范：Lombok（实体 @Getter / 服务 @RequiredArgsConstructor / @Slf4j / 记录类 @Builder）+ MapStruct（`ImageDraftMapper` 负责 NormalizedItem → ImageDraft 映射）；方法 ≤ 50 行；ArchUnit 7 条模块边界规则
- 数据模型：22 张表

未完成：

- worker 派生管线（裁切/WebP/AVIF）、审核队列与标签归类、分类归档到 `categories`
- 对外内容接口（列表 / 检索 / 下载配额与下载日志）
- 前端三端（admin-web / portal-web / mobile）页面与 `contracts/` OpenAPI 产出

## 合规底线

- 内容源仅限 CC0 / 公有领域、自有 AI 生成、UGC（带授权协议）、商业采购授权
- **不接入** Unsplash / Pexels / Pixabay 做壁纸再分发，条款明确禁止该应用形态
- 每张图入库必须留许可快照与 `provenance`，这是遭遇投诉时的唯一举证材料
