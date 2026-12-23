# ADR-009：统一声明式 Web 采集引擎、单文件图源预设、Push 通道与图片元信息落库

- 状态：已采纳
- 日期：2026-12-22
- 相关章节：方案 6.1 / 6.2；ADR-001 / ADR-007

## 背景

1. 采集入口受限，需要把各类图源统一纳入：公开 REST API、服务端渲染网页、需要登录或 JS 渲染的页面、本地目录/网盘导出、以及用户在浏览器里能看到的任意页面；"只自己看、不发布"的场景下，权利位不可分发即自动进入 `PRIVATE`。
2. 现有声明式适配器把 api（HTTP + JSON + JSON 路径 + 页码分页）与 site（HTTP + HTML + CSS + 详情页）写死成两种 profile，缺少：单文件预设、XPath、属性回退、一帖多图展开、offset/cursor 分页、自定义 Cookie/Header、登录失效识别、访问引擎切换（HTTP / 浏览器渲染）。
3. 入库属性会丢失：`cms_images` 只有少量列，未解析 EXIF/IPTC/XMP/ICC 等图片固有元信息，没有原图下载地址、真实 MIME、字节数、内容哈希，来源侧扩展属性也无处存放。
4. 计划通过 Chrome 扩展在已打开的网页上勾选图片推送（Push 模式）；QQ 频道网页 `pd.qq.com` 实测为 Nuxt/Vite SPA（HTML 外壳 + JS 渲染，无服务端内容）；Telegram 等平台后续再评估。

## 决策

### 1. 统一声明式 Web 采集引擎（四层 + 编排器）

一个声明式 Web 源由四层参数 + 编排策略组成。旧的 `ApiProfile` / `SiteProfile` 保留为兼容配置，由同一引擎编译执行：

- **访问 Request**：`method`、`url` 模板与 `params`、`headers`（含 Cookie，值只允许 `${ENV}` 引用）、`body`、`engine: http | browser`（后续）、`delay-ms`、超时与重试。
- **解析 Parse**：`format: auto | json | html | xml | text`（auto 按 Content-Type 与内容探测，可显式指定）。
- **提取 Extract**：按格式选择查询语言——JSON 用路径表达式（`json:data[0].id`），HTML/XML 用 `css:` 或 `xpath:`（jsoup 1.24 已内置 `selectXpath`），文本用 `regex:`；取值方式 `text / attr / html / style-url`；变换 `absolute-url / url-hash / trim / default / split`；`attrs: [data-original, src]` 属性回退取原始 src；`all: true` 把节点下的多张图展开成多个 `Candidate`。
- **映射 Map**：字段映射到 `NormalizedItem`，含 `originalUrl` 与 `extra`（来源侧任意属性，原样落 `provenance.remote`）。
- **编排 Orchestrator**：`pagination: none | page | offset | cursor | next-link`（游标可来自 JSON 路径或 HTML 下一页链接）；`detail` 二次请求（列表 → 详情）；`steps` 多步请求共享变量（换 token、频道 → 子频道 → 消息）；`login.detect` 命中登录页即报"登录态失效，请更新环境变量"。

配置表达不了的继续写代码适配器（`IngestAdapter`）：请求签名、OAuth 授权流、跨数组 join（如 X 的 `attachments.media_keys → includes.media`）、事件流（WebSocket / 网关 / Webhook）。`engine: browser` 只用于公开但必须 JS 渲染的页面，按需引入。

### 2. 单文件图源预设

- 每个图源一个文件：`presets/{api,html,directory}/<name>.yaml`（或 `.json`），文件头 `type: api | html | directory`，其余字段与 `sources.config` 同构（kebab-case，`AdapterConfigParser` 严格解析，未知键报错）。
- 新增 `PresetAdapterProvider implements AdapterDefinitionProvider`：启动扫描 `classpath:/ingest/presets/**` 与外部目录 `wallora.ingest.preset-dir`；文件名重名直接启动失败。
- 优先级沿用 ADR-001：库内配置 > 外部预设 > 内置预设 > 代码 Bean；库内同名配置为覆盖型，`enabled=false` 停用。
- 预设文件不得出现明文密钥，只写 `${ENV_NAME}`；引用未设置的环境变量在加载/保存时失败。

### 3. Push 通道与 Chrome 扩展

- 新适配器类型 `PUSH`：`POST /api/admin/push`（管理端 JWT 鉴权）接收 multipart（manifest JSON + 图片字节）或 JSON URL 列表，写入 `ingest_push_inbox` 表并触发 `chrome-push` 图源批次；`PushAdapter` 负责 discover / acquire / normalize。
- 两种上传模式：`bytes`（扩展在页面上下文 `fetch(url, {credentials:'include'})` 取二进制后上传，适配登录墙、防盗链、SPA）与 `url`（服务端带 `Referer: pageUrl` 下载）。
- Chrome 扩展（Manifest V3，`apps/chrome-extension/`）：权限最小化（最终权限与面板模式见「分期 3 后续完善」）；扫描 `img.src / currentSrc / srcset`、`<picture>`、CSS `background-image`、指向图片的 `<a href>`，从页面顶部自动分段滚动触发懒加载，按页面视觉顺序（从上到下、从左到右）展示，支持侧边栏 / 浮动面板勾选推送，右键单图直接推送。每张图携带 `originalUrl / pageUrl / pageTitle / alt / naturalWidth / naturalHeight / referrer / capturedAt / extensionVersion`。
- 幂等：`externalId = sha256(bytes)`（bytes 模式）或 `sha256(pageUrl + originalUrl)`（url 模式）；权利位 `unknown()` → `PRIVATE`。

### 4. 图片元信息落库不丢

- Flyway V16：`cms_images` 增 `original_url`、`content_type`、`file_size`、`sha256`（建索引）、`image_meta jsonb`。
- `NormalizedItem` 增 `originalUrl`（原图下载地址）与 `extra`（来源侧任意属性，映射时并入 `provenance.remote`）；各适配器补齐 `originalUrl`。
- 入库管道存原图前统一富化（`ImageMetadataExtractor`，依赖 `com.drewnoakes:metadata-extractor 2.19.0`）：魔数探测真实 MIME 与格式、字节数、SHA-256、EXIF/IPTC/XMP/ICC 全量目录（按 目录名 → 标签名 → 描述 保存，不挑字段）；GPS 坐标仅在 `wallora.ingest.extract-gps=true` 时输出（默认关闭，避免隐私信息默认入库）；解析异常不阻塞入库，原因记入 `image_meta.extractError`。
- 原图字节原样存储、不重编码；`ingest_items.normalized` 快照包含 `provenance / extra / originalUrl`；管理端图片详情返回新增字段。
- 后续项：发现阶段原始响应（API JSON / HTML 片段）统一留档到 `raw_key` 供规则重放（当前站点/目录适配器仍写摘要）。

### 5. 平台落点

- 贴吧：html 预设（offset 分页、详情多图、Cookie 环境变量、登录检测）。
- X / Facebook：官方 API 写专用适配器（X 需要 media join 与 OAuth 用户 token；Facebook 为游标分页 + 应用审核），或由 Chrome 扩展在登录后的页面直接推送。
- QQ 频道：`pd.qq.com` 为 SPA，纯 HTTP 拿不到帖子内容；由 Chrome 扩展 Push 覆盖（浏览器已渲染且携带登录态），后续可选 `engine: browser` 做服务端渲染抓取。
- Telegram（后续）：公开频道 `t.me/s/<channel>` 为服务端渲染 HTML，可走 html 预设；私有群/频道走 Bot API 专用适配器。
- 其它通道规划：crawl / sitemap、自动提取（`og:image` / `twitter:image` / JSON-LD）、RSS/Atom、压缩包/导出包、WebDAV/S3 目录同步。

## 后果

- 正面：新增图源优先落单文件预设或代码适配器，共用同一入库管道；图片属性、来源、采集方式完整落库并可回查；登录墙与 SPA 站点无需服务端抓取即可收集。
- 代价：配置面扩大（选择器语法、翻页与多步编排需测试覆盖）；Chrome 扩展需独立维护；EXIF 全量目录可能含隐私字段（GPS 默认关闭，仅私有源使用）。
- 未采纳：引入脚本引擎（安全与调试成本高，沿用 ADR-001 结论）；服务端保存平台 Cookie 抓取登录页（会话与条款风险高，改为扩展推送用户自己的浏览器会话）；逆向 QQ 频道内部接口。

## 实施分期

1. 本 ADR + V16 元信息落库（`originalUrl / content_type / file_size / sha256 / image_meta`、`NormalizedItem.originalUrl/extra`、元信息富化、管理端详情返回）。
2. 统一声明式 Web 引擎 + 单文件预设加载（兼容旧 site/api 配置）。
3. Push 通道（`ingest_push_inbox` + `POST /api/admin/push` + `PushAdapter`）与 Chrome 扩展。
4. 平台预设与后续通道：贴吧预设、QQ 频道 pd.qq.com（扩展推送 / browser 引擎）、Telegram 公开频道、crawl / feed / archive。

## 实现落地记录

### 分期 1（元信息落库，已完成）

- Flyway V16；`Image / ImageDraft / NormalizedItem` 扩展；`ImageMetadataExtractor`（`ingest.support`）+ `ImageTypeDetector` 魔数探测；`wallora.ingest.extract-gps` 默认 false；`ImageDraftMapper` 生成新列并通过 `extra → provenance.remote` 保留来源侧属性；管理端 `GET /api/admin/images/{id}` 返回 `originalUrl / contentType / fileSize / sha256 / imageMeta`；OpenAPI 与两端类型已重新生成。

### 分期 2（统一声明式引擎 + 单文件预设，已完成）

- **统一引擎的落地形态**：不新增第二套配置 schema，而是把共享能力下沉到 `ingest.support`（`Selectors` 支持 `css:` / `xpath:`；`EnvResolver` 公共化）并扩展 `SiteProfile` 与 `ApiProfile`，两者继续与 `sources.config` 同构，旧配置字段缺省时行为不变（Spring Boot 构造绑定要求 record 仅保留规范构造器，不提供重载构造）。
  - `SiteProfile` 新增：`headers`（`${ENV}`，作用于列表/详情/图片，robots 请求不携带）、`pagination`（`page` / `offset`（`step` 必填）/ `next-link`（`next-selector` + `next-attr`））、`image-attrs` 与 `detail-image-attrs` 属性回退、`max-images`（>1 时详情页多图在 discover 阶段解析，展开为 `链接哈希#序号` 候选，序号从 1 开始）、`login-detect-selector` / `login-error`、`extra-fields`。
  - `ApiProfile` 新增：`pagination.mode` = `page` / `offset` / `cursor`（`cursor-param` + `cursor-path` 从响应 JSON 读下一页游标，首轮空游标不发参数；`offset` 以 `default-size` 为步长、`start-page` 可为 0）、`fields.images-path` + `fields.image-item-path`（数组展开为 `{externalId}#{序号}` 候选）、`fields.extra`（键 → JSON 路径，落 `extra`）；模板变量新增 `{offset}` `{cursor}`；body 字符串解析 `${ENV}`；`JdkHttpTransport` 对 429 按 `Retry-After`（上限 10s）退避重试，其余 4xx 仍不重试。
- **单文件预设**：`PresetAdapterProvider implements AdapterDefinitionProvider`（`name=presets`、`overrides=true`、`order=50`）。扫描 `classpath:ingest/presets/**` 与 `wallora.ingest.preset-dirs`（递归 `.yaml/.yml/.json`，跳过 `.` / `_` 前缀文件）。文件顶层 `type: api | html | directory`（`html` 与 `site` 等价，均注册为 `AdapterType.SITE`），其余字段与 `sources.config` 同构并经 `AdapterConfigParser` 严格解析；同级重名、未知键、未知 type、`${ENV}` 未设置、目录不存在均启动即失败；外部预设同名覆盖内置预设。
- **合并顺序**：`AdapterDefinitionProvider` 增加 `order()`，注册表按 `overrides` 再按 `order` 排序：代码 Bean（严格）→ 内置预设 / YAML（严格，order 10 / 20）→ 外部预设（覆盖型，order 50）→ 数据库（覆盖型，order 100）。即优先级：库内配置 > 外部预设 > YAML > 内置预设 > 代码 Bean。
- **内置预设**：`modules/wallora-ingest/src/main/resources/ingest/presets/html/tieba.yaml`（贴吧 offset 分页、详情多图、属性回退，`redistributable=false` 入库即 PRIVATE；需要登录态时取消注释 `headers.Cookie: "${TIEBA_COOKIE}"`）。
- **未完成（后续分期）**：`engine: browser`、X/Facebook 专用适配器、crawl / feed / archive 通道（Push 通道与 Chrome 扩展见分期 3，已完成）。

### 图源管理预置（已完成）

- 新增 `SourceRegistrySync`：应用就绪时把已注册的适配器（代码 Bean / YAML / 单文件预设）登记为 `ingest_sources` 运行镜像行（`config` 为空、`enabled=true`），使内置预设（如 `tieba`）在「图源管理」与「采集任务」中可见、可停用；已存在同名行不覆盖。
- Flyway V18 预置外部平台图源（库内定义、默认停用）：`facebook`（声明式 Graph API：`/me/photos`，cursor 分页，`${FB_ACCESS_TOKEN}`，填好环境变量后在管理端启用）、`x-twitter` / `qq-channel`（占位，待 X API 专用适配器与 Push 通道接入）。
- `SourceAdminService.update` 启用校验：启用库内配置源时同样校验配置与环境变量（缺 `${ENV}` 直接 400）；空配置且无注册适配器的占位行不允许启用。
- Flyway V17 修正 V16 的 `sha256 char(64)` → `varchar(64)`（V16 保持已应用校验和不变，V17 幂等转换）。

### 分期 3（Push 通道 + Chrome 扩展，已完成）

- **适配器类型**：`AdapterType.PUSH`；`PushAdapter`（`ingest/adapter/push`，固定 sourceKey `chrome-push`，启动后由 `SourceRegistrySync` 自动登记到图源管理）。`PushInboxPort`（`ingest.spi`）端口倒置，pipeline 侧 `PushInboxAdapter` 基于 `ingest_push_inbox` 与 `StorageService` 实现（`S3StorageService` 补齐 `read`）。
- **表**：Flyway V19 `ingest_push_inbox`（id、external_id 唯一、status `pending|processed`、original_url、content_type、staged_key、payload jsonb、last_error、时间戳，索引 `(status, id)`）。
- **接口**：`POST /api/admin/push`（`@RequirePermission("ingest:run")`）：
  - `application/json`：`{ items: [{ originalUrl, pageUrl, pageTitle?, alt?, naturalWidth?, naturalHeight?, referrer?, capturedAt?, extensionVersion? }] }`，URL 模式；
  - `multipart/form-data`：`manifest` part（同上 JSON）+ 可选 `file0`/`file1`…（按 items 下标对应），带文件条目为 bytes 模式；
  - `PushIngestService` 校验（1–200 条、URL 仅 http/https、bytes/originalUrl 至少一个）→ 计算幂等键（bytes = SHA-256 内容；URL = SHA-256(pageUrl + "\n" + originalUrl)）→ bytes 暂存 `push/staging/{sha256}` → 写收件箱 → 立即触发 `pipeline.run("chrome-push", "", queued, "push")` → 返回 `{ received, queued, duplicates, batch }`。
- **取回与状态**：`PushAdapter.acquire` bytes 模式读暂存对象、URL 模式带 `Referer: pageUrl` 下载；取回成功即 `markProcessed`（并清理暂存对象），取图失败 `markFailed` 保留 `pending` 下次重试。`normalize` 产出 `source=chrome-push`、`rightsFlags=unknown()`（PRIVATE）、`sourcePage=pageUrl`、`originalUrl`、`extra=payload`、`provenance={"via":"push","channel":"chrome-extension"}`。
- **Chrome 扩展**（`apps/chrome-extension/`，Manifest V3，免构建）：类 Image Downloader 的侧边栏/浮动面板 —— 扫描 `<img>` / CSS 背景图 / 图片链接，支持尺寸、类型、布局、网址筛选，按页面视觉顺序展示缩略图网格勾选；推送时在页面上下文 `fetch(credentials:'include')` 抓字节（失败退回 URL 模式）；右键菜单「推送到 Wallora」单图快捷推送。具体权限、筛选、布局与面板模式见下方「分期 3 后续完善」。配置（服务地址 + 管理员 Bearer Token + 布局/尺寸/面板模式）存 `chrome.storage.local`。
- **配套**：`application.yml` 增加 `spring.servlet.multipart` 25MB/256MB；OpenAPI 增加 `/api/admin/push` 与 Schemas、`SourceView.adapterType` 与 `BatchView.trigger` 枚举加入 `push`；管理端图源管理显示「推送」类型并隐藏其编辑按钮；推送单批上限默认 200 条（`wallora.ingest.max-pushing-count`）。

### 分期 3 后续完善（2026-12-22，已完成）

- **Push 链路与权限加固**
  - `WebConfig` 的 CORS `allowedOriginPatterns` 追加 `chrome-extension://*`，扩展跨域调用 `POST /api/admin/push` 不再被 403 拒绝。
  - `ImageDimensions` 对 JDK ImageIO 不识别的格式增加头部解析：WebP（VP8X / VP8L / VP8）与 AVIF/HEIC（ISO BMFF `ispe` 盒取面积最大项），解决 QQ 频道等 CDN 返回 AVIF 时入库报「无法识别图片格式」。
  - 元信息、JSON 快照与推送 payload 统一清洗 NUL / C0 控制字符（保留 `\t\n\r`），避免 PostgreSQL jsonb `22P05` 导致入库失败并掩盖真实异常。
  - bytes 模式暂存对象 key 为 `push/staging/{sha256}`，位于 `StorageService` 根目录（`wallora.storage.local-root` / `WALLORA_STORAGE_ROOT`，切 S3 后写对象存储）；待处理条目处理成功后在事务 `afterCommit` 删除暂存文件，避免回滚后「pending 但暂存缺失」；`findPending` 对缺失暂存的 pending 行记录失败并跳过，避免阻塞队首。
  - 重复推送记录 INFO 日志，全部重复时也写一条 `skipped` 批次；`PushResult.failures` 返回失败条目的 `externalId` + 原因，扩展端按原因汇总展示并写入悬停提示。
  - 重试语义：`pending` 且 `last_error` 非空的条目再次推送视为客户端显式重试——覆盖参数与暂存字节、清空 `last_error` 并重新入队触发批次；排队中尚未失败的条目仍按重复跳过；已处理但未落库的条目重新入队。
- **Chrome 扩展 0.5.3 / 0.5.4 / 0.5.5 / 0.5.6 / 0.5.7 / 0.5.8 / 0.5.9 / 0.5.10 / 0.5.11 / 0.5.12 / 0.5.13 / 0.5.14 / 0.5.15 / 0.5.16**
  - **面板模式**：默认 Side Panel；设置新增「面板显示方式」，通过 `chrome.storage.local` 的 `walloraPanelMode=sidepanel|popup` 控制。`background.js` 读取设置调用 `chrome.sidePanel.setPanelBehavior({openPanelOnActionClick})`，浮动模式下由 `chrome.action.onClicked` 创建 `type=popup` 的独立窗口（记录窗口 ID 以复用）；浮动面板 URL 携带 `?tabId=&windowId=` 绑定目标标签页，只监听该标签页加载/关闭事件，不随其他标签页切换。
  - **扫描**：初次扫描先回到页面顶部，再按约 85% 视口高度逐段向下滚动（`behavior:"instant"`，每段等待 120ms，上限 15 秒 / 300 段）触发懒加载并收集 `<img>`（优先 `img.src`，回退 `data-src/data-original/data-lazy-src`）、CSS 背景图与图片链接；结束后恢复原滚动位置；按页面视觉位置（从上到下、从左到右）排序，最多返回 800 条；未到底部时返回 `truncated` 并在顶部提示「页面过长，仅扫描到部分内容」。0.5.4 起筛选栏出现「继续」按钮，通过 `resumeFrom` 从上次扫描最后视口的顶部接续向下扫描（保留一屏重叠），合并结果时保留已扫描列表与勾选并追加新图片；「重扫」仍从顶部开始。0.5.5 起筛选栏新增「从此处扫」按钮（原「当前位置」，`fromCurrent: true`），从用户手动滚动到的当前页面位置向下扫描并合并到现有列表，适合无限滚动页面刷新后手动滚回原位置续采；页面侧通过 `window.__walloraActiveScanId` 使旧扫描在新扫描启动后自动退出，避免并发抢滚动条。同页重扫保留仍存在的勾选项，切换页面清空。0.5.6 起顶栏新增「功能说明」问号按钮，点击悬浮展示各功能与操作说明（与设置气泡互斥，Esc/点击空白关闭）。0.5.7 修复筛选下拉选中后未自动收起导致菜单遮挡操作按钮的问题（选中单选项/回车即收起，`.bar-actions` 层级高于筛选菜单）。0.5.8 将原「清除」拆分为筛选药丸后的「清除筛选」（清筛选 + 恢复默认方形布局，无生效筛选时禁用）与扫描操作区的「清除结果」（清空扫描列表/勾选/截断与继续状态，不影响网页与已推送图片，之后可手动滚动页面点「从此处扫」从空列表重新开始）；0.5.9 曾收紧窄侧边栏筛选药丸间距以塞进同一行；0.5.10 还原药丸原始尺寸，宽面板时「清除筛选」仍在「网址」后同一行，窄侧边栏自动换行到下一行左侧、位于扫描操作按钮前。0.5.11 「从此处扫」与「继续」结束后不再恢复原滚动位置，而是停留在本次扫描到的位置（到底为页底，超时为最后一段），文案明确向下扫描方向；「重扫」仍恢复原滚动位置。0.5.12 推送前页面上下文抓取图片字节改为最多 6 并发（`capturePickedFiles`），每张 fetch 增加 15 秒超时，抓取/上传阶段显示进度，解决 100 张批量推送串行抓取耗时 1 分钟以上的问题。0.5.13 底部操作栏改为两行，推送结果状态信息显示在按钮下方并占满整行。0.5.14 扫描与右键单图推送提交的 pageTitle 会清理站点标题开头的未读通知计数前缀（如 X/Twitter 的 "(1) "），避免入库标题以 "(1)" 开头。0.5.15 扫描自动识别 SPA 内部滚动容器（`overflow-y: auto/scroll/overlay` 或隐藏滚动条的 `overflow: hidden`，容器坐标用于继续/从此处扫），到底部后等待懒加载/无限滚动追加内容，修复 pd.qq.com 等无窗口滚动条页面扫不全的问题。
  - **筛选与布局**：尺寸（全部/小/中/大/至少 + 自定义宽高，自动记忆）、类型（JPEG/PNG/GIF/WebP/BMP/AVIF/SVG/其他）、布局（方形 1:1、宽图 16:10、竖图 3:4、列表单列大图；窄侧边栏下方图 3 列、竖图 2 列、宽图 1 列）、网址关键词/正则/排除规则；工具图标显隐筛选栏；卡片显示尺寸/格式角标；鼠标悬停提供在新标签页打开原图与下载到本地（`下载目录/Wallora/`，优先取页面上下文字节）；底部「保存到本地」「推送到 Wallora」。
  - **站点地址升级规则**（`shared.js` `IMAGE_URL_RULES`）：X / Twitter（`name=large`）、微博（`/large/`）、百度贴吧（不改写、取 `img.src`）、微信公众号（`/0`）、知乎、Bilibili、小红书、Pinterest（`originals`）、Reddit（`i.redd.it`）、Unsplash、Pexels、Pixabay（`_1280`）、Threads / Instagram（`1080x1080`）；未命中站点原样使用。
  - **推送请求**：一次提交发送**一个** `POST /api/admin/push` multipart 请求（`manifest` 包含全部勾选项 + `file0..fileN` 字节 part），非每图一请求；单批上限 200 张；右键单图同理仅一个请求。0.5.4 起推送完成后按 `failures[].externalId` 匹配幂等键（`shared.js` 的 `sha256Hex`），自动取消成功/跳过项的勾选、保留失败项勾选，便于在同一列表中分批继续采集。服务地址、令牌、布局、尺寸筛选与面板模式保存在 `chrome.storage.local`。
  - **Manifest 权限**：`activeTab / scripting / contextMenus / storage / downloads / sidePanel / tabs`；`host_permissions` 为 `http://*/*` 与 `https://*/*`（移除重复的 `optional_host_permissions`）；`side_panel.default_path = popup.html`。
- **图源官网维护**：Flyway V21 为 `ingest_sources` 增加 `homepage_url` 并回填内置/预置图源官网；`SourceRegistrySync` 为代码适配器（cleveland / met / nasa / tieba）提供默认官网；管理端图源列表新增「官网」列（「访问官网」链接），新增/编辑抽屉可维护 `homepageUrl`（仅 http/https，空串清除）。
- **派生图格式支持**：WebP 原图通过 TwelveMonkeys `imageio-webp 3.12.0` 纯 Java 解码；AVIF 等 ImageIO 不支持格式由 `ImageDerivativeDecoder` 回退调用 `ffmpeg` 转 PNG 再生成 JPEG 派生图（`wallora.image.ffmpeg-path` / `WALLORA_IMAGE_FFMPEG`、`wallora.image.ffmpeg-timeout-seconds` 默认 30s）；未安装 ffmpeg 时仅 AVIF 派生失败并告警，可调用 `POST /api/admin/images/derivatives/backfill` 补齐历史缺失图片。
