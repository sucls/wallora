# 架构总览

> 相关文档：[核心流程图](./flows.md) · [ADR 决策记录](#决策记录-adr) · [产品与开发方案](../product/plan.md) · [API 契约](../api/)

## 1. 系统全景

```mermaid
flowchart LR
  subgraph Clients["客户端"]
    P["用户端 portal-web<br/>React 19 + Vite 8 · :17001"]
    A["管理端 admin-web<br/>React 19 + antd 6 · :17000"]
    M["安卓端 mobile<br/>Flutter（规划中）"]
  end

  subgraph Server["apps/server · Spring Boot 4.2 / JDK 17 · :17080"]
    API["REST 接口层<br/>/api/v1/** 公开与账号<br/>/api/admin/** 管理<br/>/files/** 签名文件下载"]
    SEC["安全层<br/>Spring Security 无状态过滤链<br/>JWT + RBAC 权限拦截"]
    BIZ["业务模块<br/>account · content · pipeline · ingest · storage · quota · common"]
    ORM["JPA / Hibernate 7<br/>Flyway V1–V15"]
    API --> SEC --> BIZ --> ORM
  end

  subgraph Data["数据与存储"]
    DB[("PostgreSQL<br/>pg 5432")]
    OBJ["对象存储<br/>本地磁盘 data/ 或<br/>S3 兼容 R2/OSS/COS/MinIO"]
  end

  subgraph Upstream["上游图源"]
    SRC["内置 API：Cleveland / NASA / The Met<br/>声明式 API / 站点 / 本地目录"]
  end

  P -->|"REST + JWT（仅收藏等需登录）"| API
  A -->|"REST + JWT（全部需权限点）"| API
  M -.->|"规划"| API
  ORM --> DB
  BIZ --> OBJ
  BIZ -->|"采集适配器"| SRC
```

开发环境下，两个前端各自用 Vite dev server（17000 / 17001）启动并把 `/api`、`/files` 代理到 `localhost:17080`；局域网 / 单机部署由本机 nginx 80 端口按项目前缀 `/wallora/` 反代到后端 17080（`/wallora/api/**`、`/wallora/files/**`），同一 80 端口可继续挂其他项目路径，无需占用 8080 等常用端口。

**核心原则**：服务端进程无状态，持久数据只有「PostgreSQL + 对象存储」两处；存储模式可在管理端在线切换，无需重启。

## 2. 后端模块与依赖

| 模块 | 职责 |
|---|---|
| `wallora-common` | 统一响应、错误码、异常基类、公共工具 |
| `wallora-account` | 账号、设备、Spring Security + JWT + Argon2id、RBAC 角色与权限点 |
| `wallora-content` | 图片、两级分类、受控标签、合集、收藏、审核日志、标题命名词库与提供方 SPI |
| `wallora-storage` | 存储抽象（本地磁盘 / S3 兼容）、密钥配置、在线切换与本地→云同步 |
| `wallora-ingest` | 采集适配器 SPI 与实现（api / site / directory）、配置双来源解析 |
| `wallora-pipeline` | 入库管道编排、批次/条目状态机、入库校验组件链、MapStruct 映射 |
| `wallora-quota` | 配额与权益判定（表结构已建，扣减逻辑后续接入） |
| `apps/server` | 启动装配、REST 控制器、Flyway 迁移、安全配置 |

```mermaid
graph TD
  server["apps/server<br/>启动装配 + 接口 + Flyway"]
  pipeline["wallora-pipeline<br/>入库编排 / 批次 / 校验链"]
  ingest["wallora-ingest<br/>采集适配器 SPI"]
  content["wallora-content<br/>图片 / 分类 / 标签 / 词库"]
  storage["wallora-storage<br/>本地 + S3 + 同步"]
  account["wallora-account<br/>账号 / JWT / RBAC"]
  quota["wallora-quota<br/>配额 / 权益"]
  common["wallora-common<br/>响应 / 错误码 / 工具"]

  server --> pipeline
  server --> ingest
  server --> content
  server --> storage
  server --> account
  server --> quota
  pipeline --> ingest
  pipeline --> content
  pipeline --> storage
  pipeline --> common
  ingest --> common
  content --> common
  storage --> common
  account --> common
  quota --> common
```

**依赖方向由 ArchUnit 强制**：下层模块不得反向依赖 `wallora-pipeline`；`wallora-ingest` 不得依赖 `content` / `account` / `quota` / `storage`（跨模块只通过对方暴露的服务或 DTO，不直接注入对方仓储）。

## 3. 部署拓扑（首版单机）

```mermaid
flowchart TB
  subgraph Users["访问端"]
    W["PC 浏览器<br/>用户端 + 管理端静态资源"]
    APP["安卓 App（规划）"]
  end

  subgraph Host["云主机（单机首版）"]
    RP["Nginx / 反向代理<br/>静态资源 + /api 反代（规划）"]
    SRV["wallora-server :17080<br/>Spring Boot 进程（无状态）"]
    PG[("PostgreSQL<br/>持久磁盘 / 云数据库")]
  end

  subgraph Store["对象存储"]
    S3["本地磁盘 data/<br/>或 S3 兼容桶<br/>R2 / 阿里云 OSS / COS / MinIO"]
  end

  W --> RP --> SRV
  APP -.-> SRV
  SRV --> PG
  SRV --> S3
```

部署要点：

- 生产必填：`WALLORA_AUTH_SECRET`（≥32 位）、`WALLORA_SIGN_SECRET`、`WALLORA_CORS_ORIGINS`、管理员引导账号；生产禁用 `WALLORA_SEED_LOCAL_ENABLED`。
- 多副本时，定时采集调度（`wallora.ingest.schedule.enabled`）只开一个实例或改用外部触发。
- 本地磁盘存储模式必须挂持久卷；上云建议改用 S3 兼容对象存储并定期做数据库快照 / `pg_dump`。

## 4. 数据模型

Flyway V1–V15 共建 **33 张表**，按模块统一前缀：

| 前缀 | 归属 | 主要表 |
|---|---|---|
| `sys_` | 账号与系统 | `sys_users`、`sys_roles`、`sys_role_permissions`、`sys_devices`、`sys_audit_logs` |
| `cms_` | 内容 | `cms_images`、`cms_image_files`、`cms_categories`、`cms_tags`、`cms_image_tags`、`cms_collections`、`cms_collection_items`、`cms_favorites`、`cms_favorite_folders`、`cms_review_logs`、`cms_home_hero_slots`、`cms_title_themes`、`cms_title_terms`、`cms_title_theme_aliases`、`cms_title_theme_categories`、`cms_title_theme_tags` |
| `ingest_` | 采集 | `ingest_sources`、`ingest_batches`、`ingest_items`、`ingest_check_configs` |
| `stat_` | 统计 | `stat_analytics_events`、`stat_download_logs` |
| `quota_` | 权益与配额 | `quota_products`、`quota_orders`、`quota_memberships`、`quota_daily_quota` |
| `storage_` | 存储配置 | `storage_settings` |

核心关系（简化 ER）：

```mermaid
erDiagram
  CMS_CATEGORIES ||--o{ CMS_CATEGORIES : "父子两级"
  CMS_CATEGORIES ||--o{ CMS_IMAGES : "归类 category_id"
  CMS_IMAGES ||--o{ CMS_IMAGE_TAGS : "关联"
  CMS_TAGS ||--o{ CMS_IMAGE_TAGS : "关联"
  CMS_IMAGES ||--o{ CMS_FAVORITES : "关联"
  CMS_IMAGES ||--o{ CMS_COLLECTION_ITEMS : "关联"
  CMS_COLLECTIONS ||--o{ CMS_COLLECTION_ITEMS : "关联"
  CMS_IMAGES ||--o{ CMS_HOME_HERO_SLOTS : "首页首屏 3 槽位"
  CMS_IMAGES ||--o{ CMS_IMAGE_FILES : "派生文件"
  CMS_IMAGES ||--o{ CMS_REVIEW_LOGS : "审核流水"
  INGEST_SOURCES ||--o{ INGEST_BATCHES : "关联"
  INGEST_BATCHES ||--o{ INGEST_ITEMS : "关联"
  CMS_TITLE_THEMES ||--o{ CMS_TITLE_TERMS : "词条"
  CMS_TITLE_THEMES ||--o{ CMS_TITLE_THEME_ALIASES : "别名"
  CMS_TITLE_THEMES ||--o{ CMS_TITLE_THEME_CATEGORIES : "关联分类"
  CMS_TITLE_THEMES ||--o{ CMS_TITLE_THEME_TAGS : "关联标签"
  CMS_CATEGORIES ||--o{ CMS_TITLE_THEME_CATEGORIES : "关联"
  CMS_TAGS ||--o{ CMS_TITLE_THEME_TAGS : "关联"
```

- 图片状态：`pending_review / published / rejected / disabled`，可见性 `public / private`；公开接口只返回 `published + public`。
- 受限来源（`redistributable=false`）入库即 `PRIVATE`，不进入公开分发。
- 完整字段定义见 [方案文档「六、数据模型」](../product/plan.md) 与 `apps/server/src/main/resources/db/migration/`。

## 5. 技术栈与工程约束

| 层 | 选型 |
|---|---|
| 后端 | Java 17、Spring Boot 4.2（BOM 管理，不继承 parent）、Maven 多模块、Spring Security、Nimbus JOSE+JWT、Argon2id、JPA/Hibernate 7、Flyway、PostgreSQL、Lombok + MapStruct、Spring Boot Actuator |
| 管理端 | React 19 + Vite 8 + TypeScript + antd 6 + TanStack Query + React Router |
| 用户端 | React 19 + Vite 8 + TypeScript + TanStack Query + React Router + GSAP 3（幻映秀场 17 幕，独立懒加载分包） |
| 契约 | `contracts/openapi.yaml` + `openapi-typescript` 生成两端类型（`npm run gen:api`） |
| 质量 | JUnit 5 + Mockito + AssertJ + ArchUnit；Playwright（本机 Edge）UI 冒烟脚本 |

工程纪律：

- 实体只用 `@Getter` + `@NoArgsConstructor(PROTECTED)`，状态变更走领域方法，不开放 setter。
- 单方法不超过 50 行；实体不出模块边界；`apps/server` 不放业务判断。
- 枚举以小写入库（`ImageStatusConverter` 等），与数据库默认值、check 约束、原生 SQL 一致。
- 声明式适配器配置：YAML（`wallora.ingest.sites` / `apis`）与库内 `ingest_sources.config` 同构，kebab-case，未知键报错；优先级「库内配置 > YAML > 代码 Bean」。
- 任务计划、草稿、个人笔记等过程材料不入库；历史在 git 提交记录中。

## 决策记录（ADR）

| 编号 | 决策 |
|---|---|
| [ADR-001](./ADR-001-declarative-adapters-and-db-config.md) | 声明式适配器与「YAML + 数据库」双配置来源 |
| [ADR-002](./ADR-002-auth-jwt-and-scheduled-ingest.md) | 无状态 JWT 鉴权与全局轮询式定时采集 |
| [ADR-003](./ADR-003-portal-web-anonymous-and-mirage-stage.md) | 用户端匿名浏览、公开内容链路与「幻映秀场」 |
| [ADR-004](./ADR-004-category-tree-keywords-and-tags.md) | 两级分类、分类检索关键词与受控标签 |
| [ADR-005](./ADR-005-standard-security-stack.md) | 接入标准安全栈（Spring Security + Nimbus JOSE+JWT + Argon2id） |
| [ADR-006](./ADR-006-s3-storage-and-admin-suite.md) | S3 兼容对象存储扩展与管理端内容运营套件 |
| [ADR-007](./ADR-007-title-lexicon-and-provider-spi.md) | 标题命名从硬编码迁移到数据库词库，并预留提供方 SPI |
| [ADR-008](./ADR-008-rbac-online-storage-and-ingest-task.md) | 管理端 RBAC 权限点、存储在线配置切换与采集任务流程 |
| [ADR-009](./ADR-009-unified-web-ingest-presets-push-and-metadata.md) | 统一声明式 Web 采集引擎、单文件图源预设、Push 通道与图片元信息落库 |
| [ADR-010](./ADR-010-app-release-backend.md) | 应用发布后台化：APK 版本入库、管理端发布/回滚，nginx 仅作公共服务 |
| [ADR-011](./ADR-011-personal-access-tokens.md) | 个人访问凭证（PAT）：扩展与发布脚本的 scoped 长期凭证、吊销与使用记录 |
