# 核心流程图

> 配套：[架构总览](./overview.md) · [API 契约](../api/) · 代码位置以 `modules/` 与 `apps/server` 为准。

## 1. 登录与请求鉴权（JWT + RBAC）

```mermaid
sequenceDiagram
  autonumber
  participant U as 浏览器（用户端 / 管理端）
  participant SEC as Spring Security 过滤链
  participant AUTH as AuthService / TokenService
  participant DB as PostgreSQL
  U->>SEC: POST /api/v1/auth/login（邮箱或手机号 + 密码）
  SEC->>AUTH: 校验凭据（Argon2id，存量 BCrypt 自动升级）
  AUTH->>DB: 读取 sys_users
  AUTH-->>U: accessToken（2h）+ refreshToken（30d）
  U->>SEC: 请求 /api/admin/**（Authorization: Bearer）
  SEC->>AUTH: JwtAuthFilter 校验 HS256 签名与有效期
  alt 令牌无效或过期
    SEC-->>U: 401 统一错误 JSON
  else 令牌有效
    SEC->>SEC: 写入 SecurityContext / AuthContext
    SEC->>SEC: PermissionInterceptor 校验 @RequirePermission
    alt 缺少权限点
      SEC-->>U: 403 统一错误 JSON
    else 校验通过
      SEC-->>U: 200 统一响应
    end
  end
```

- 用户端匿名可浏览公开内容；收藏等操作触发登录，登录后自动续做挂起操作；access 过期时用 refresh 静默续期并重试一次。
- 管理端接口全部经 `@RequirePermission` 实时校验（未声明权限点默认 403），`/api/v1/auth/me` 返回 `permissions` 供前端动态过滤菜单。
- 角色与权限点存于 `sys_roles` / `sys_role_permissions`（内置 `admin` 全部权限、`user` 无管理端权限，均不可删）。

## 2. 采集入库管道

```mermaid
flowchart TD
  T["触发：IngestScheduler 定时轮询（仅启用 sync 的声明式图源，默认 5 分钟）<br/>或管理端 POST /api/admin/ingest/runs"] --> B["创建 ingest_batches 批次记录<br/>（定时扫描无新增时不建批次）"]
  B --> DEF["解析图源定义<br/>库内 sources.config 优先，其次 YAML / 内置 Bean"]
  DEF --> KIND{"适配器类型"}
  KIND -->|api| A1["Cleveland / NASA / The Met<br/>或声明式 ApiProfile"]
  KIND -->|site| A2["声明式 SiteProfile<br/>HTML 选择器 + robots 守卫"]
  KIND -->|directory| A3["本地目录扫描<br/>相对路径作 external_id，幂等"]
  A1 --> DISC["discover 候选列表"]
  A2 --> DISC
  A3 --> DISC
  DISC --> LOOP["逐条处理：acquire → normalize<br/>NormalizedItem → ImageDraft（MapStruct）"]
  LOOP --> VERIFY["verify：IngestCheckRegistry 顺序执行已启用组件<br/>file-size · dimensions-valid · min-long-side · min-aspect-ratio · rights-present<br/>开关与参数由库内 ingest_check_configs 覆盖 yml 默认值"]
  VERIFY -->|任一组件拒绝| FAIL["ingest_items = failed（记录原因）"]
  VERIFY -->|全部通过| DUP{"幂等检查<br/>(source, external_id) 已存在？"}
  DUP -->|是| SKIP["skipped（不占 limit）"]
  DUP -->|否| STORE["下载原图 / raw → StorageService 写入对象存储<br/>Image.create 落库 cms_images"]
  STORE --> VIS{"来源与上架策略"}
  VIS -->|"目录源 autoPublish 且可分发"| PUB["published + public"]
  VIS -->|"待审核"| PEND["pending_review"]
  VIS -->|"redistributable=false（受限来源）"| PRIV["PRIVATE（不对外）"]
  FAIL --> DONE["更新批次计数 / 状态<br/>单源失败隔离，不阻塞其他图源"]
  SKIP --> DONE
  PUB --> DONE
  PEND --> DONE
  PRIV --> DONE
```

校验门槛依据：长边 ≥ 1200 为 1080p 派生留余量；高宽比 ≥ 0.85 适配手机竖屏壁纸画布。拆成组件链后运营可在管理端「校验组件」页按需启停与调参，无需重启。

## 3. 图片标题命名（词库匹配 + 提供方 SPI）

```mermaid
flowchart LR
  Q["GET /api/admin/images/title-suggestion<br/>?imageId= &categoryId= &categorySlug= &exclude="] --> SVC["TitleSuggestionService<br/>按 wallora.title-suggestion.provider 选择提供方<br/>默认 lexicon，未注册自动回落"]
  SVC --> PROV["LexiconTitleSuggestionProvider"]
  PROV --> CTX["组装 TitleSuggestionContext<br/>imageId · 当前标题 · 分类 / 父类目 · 标签"]
  CTX --> MATCH{"TitleLexicon 主题匹配优先级"}
  MATCH --> P1["1 直属分类绑定<br/>cms_title_theme_categories.category_id"]
  P1 -->|未命中| P2["2 父类目绑定"]
  P2 -->|未命中| P3["3 标签加权<br/>cms_title_theme_tags：style/subject=3 · place=2 · color=1"]
  P3 -->|未命中| P4["4 历史 slug / 别名<br/>cms_title_theme_aliases"]
  P4 -->|未命中| P5["5 默认主题（featured）"]
  P1 --> GEN["按主题词条组合候选标题"]
  P2 --> GEN
  P3 --> GEN
  P4 --> GEN
  P5 --> GEN
  GEN --> DEDUP["避开当前标题与库内已存在标题"]
  DEDUP --> RESP["响应：候选标题 + 命中主题与方式（matchedBy）+ provider"]
```

- 词库数据存于 `cms_title_themes` / `cms_title_terms` / 别名 / 分类绑定 / 标签绑定，管理端「命名词库」页维护后即时生效。
- 同一分类绑定多个主题时，按图片标签对各主题的加权得分挑选；SPI 允许后续接入第三方命名 API 或按图识别 AI。

## 4. 存储配置、同步与在线切换

```mermaid
flowchart TD
  PAGE["管理端「存储管理」"] -->|GET /api/admin/storage| INV["存储概览：当前模式、S3 配置与库存"]
  PAGE -->|PUT /api/admin/storage/config| CFG["写入 storage_settings 覆盖项<br/>（未填字段回落环境变量，密钥不回显）"]
  CFG --> RT["StorageRuntime 合并生效配置"]
  PAGE -->|POST /api/admin/storage/probe| PROBE["探测目标桶连通性"]
  PAGE -->|POST /api/admin/storage/sync| SYNC["StorageSyncService<br/>把本地 images/ raw/ 幂等同步到目标桶"]
  PAGE -->|"POST /api/admin/storage/provider（local / s3）"| SW["切到 s3 前先自动探测"]
  RT --> ROUTER["StorageRouter 按 provider 动态委派"]
  ROUTER --> LOCAL["LocalStorageService<br/>本地磁盘 + HMAC 签名 URL"]
  ROUTER --> S3["S3StorageService<br/>S3 兼容：R2 / OSS / COS / MinIO"]
  INV --> OUT["对外图片地址由服务端即时签名（6h 有效）"]
  PROBE --> OUT
  SYNC --> OUT
  SW --> OUT
```

- 数据库只存对象 key，不存绝对 URL；切换 provider 后图片 / 下载地址自动改走对应签名逻辑。
- 切换为 S3 即时生效，无需重启；S3 客户端按配置版本重建。

## 5. 图片删除与对象清理

```mermaid
flowchart LR
  REQ["DELETE /api/admin/images/{id}<br/>或批量 action=delete<br/>（权限 images:write）"] --> SVC["AdminImageService.delete"]
  SVC --> DB["事务内删除 cms_images 记录<br/>stat_analytics_events / cms_collections.cover_image_id /<br/>stat_download_logs.image_id 外键 ON DELETE SET NULL<br/>其余关联表级联删除"]
  DB --> EVT["事务提交后发布 ImageDeletedEvent"]
  EVT --> CLEAN["ImageObjectCleanup 调用 StorageService<br/>删除原图对象文件"]
  CLEAN --> WARN["对象删除失败仅告警，不阻塞接口"]
```

## 6. 前台浏览、文件签名下载与收藏

```mermaid
flowchart TD
  HOME["用户端首页"] --> HERO["GET /api/v1/home-hero<br/>未配置时自动取最新上架 3 张补齐"]
  HOME --> LIST["GET /api/v1/images<br/>分类 slug / 标签 / 关键词 + keyset 分页<br/>仅返回 published + public"]
  LIST --> DETAIL["GET /api/v1/images/{id}"]
  DETAIL --> FILE["文件访问 GET /files/**?exp=&sig=[&download=1]<br/>HMAC 校验 + 过期时间，下载带附件头"]
  DETAIL --> FAV["收藏：POST / DELETE /api/v1/favorites/{imageId}<br/>需登录；GET /api/v1/favorites[/ids]"]
  FAV --> AUTH["access 过期 → refresh 静默续期并重试一次"]
  HOME --> STAGE["幻映秀场 /stage<br/>17 个场景独立懒加载分包"]
  STAGE --> DETAIL
```
