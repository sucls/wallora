# 管理端接口：图源与采集（阶段 1 · 开发态）

> 相关文档：图片库与标签见 `admin-content.md`；用户/角色/存储迁移见 `admin-system.md`；管理端「图源管理 → 新增/编辑」抽屉的「配置说明」浮窗列出与本文一致的字段清单。

> 所有响应统一外壳：`{ "code": 0, "message": "ok", "data": ... }`；失败时 `code` 为错误码（见 `ErrorCode`），HTTP 状态随错误码映射。
> **需要管理员令牌**：`Authorization: Bearer <accessToken>`，且账号 `role=admin`。无/无效令牌返回 401，已登录但非管理员返回 403。管理员账号通过 `WALLORA_ADMIN_EMAIL` / `WALLORA_ADMIN_PASSWORD` 首次启动引导创建（见 `docs/api/auth.md`）。

## 图源

### `GET /api/admin/sources`

列出全部图源（含代码 Bean、YAML 自动登记与库内定义）。

```json
{
  "code": 0,
  "data": [
    {
      "id": 1,
      "name": "cleveland",
      "adapterType": "api",
      "adapterBean": "com.cycads.app.wallora.ingest.adapter.api.builtin.ClevelandAdapter",
      "enabled": true,
      "configured": false,
      "config": {},
      "lastSyncAt": "2026-12-15T05:20:00Z"
    }
  ]
}
```

- `configured=false` 表示该行只是运行镜像；`config` 非空表示库内定义（覆盖 YAML/代码同名源）。
- `enabled=false`：库内定义不再产生适配器；所有源（含代码/YAML）都会被管道拒绝运行（409 / `INGEST_SOURCE_DISABLED`）。
- `homepageUrl`：图源官网地址（http/https，可为空），图源管理列表据此显示「访问官网」入口；新增/修改接口均可传（`PUT` 传空串表示清除）。

### `POST /api/admin/sources`（201）

```json
{
  "name": "cleveland-decl",
  "adapterType": "api",
  "enabled": true,
  "config": {
    "base-url": "https://openaccess-api.clevelandart.org/api",
    "path": "/artworks",
    "params": {
      "q": "{query}",
      "cc0": "1",
      "has_image": "1",
      "limit": "{maxResults}"
    },
    "items-path": "data",
    "fields": {
      "external-id": "id",
      "image-url": ["images.print.url", "images.web.url", "images.full.url"],
      "title": "title",
      "author": "creators[0].description",
      "source-page": "url"
    },
    "license-field": "share_license_status",
    "license-allowed": ["CC0"],
    "license": "CC0 1.0 Universal (Cleveland Museum of Art Open Access)",
    "license-url": "https://creativecommons.org/publicdomain/zero/1.0/",
    "redistributable": true,
    "attribution-required": false,
    "category-hint": "art",
    "sync": { "query": "landscape", "limit": 20 }
  }
}
```

- `sync`（可选）：写了即参与定时采集（`{query, limit, enabled}`，`enabled` 缺省 true）；不写则只能手工触发。

- `config.name` 可省略（服务端补为 `name`）；若填写则必须与 `name` 一致。
- 保存前按运行时链路校验：未知键、缺 `license`、缺 `items-path`、未知模板变量、`${ENV}` 未设置、缺 `license-allowed`、目录图源的 `path` 不存在或 `manifest.json` 损坏等均返回 400 且不落库。
- `adapterType` 支持 `api` / `site` / `directory`（均为声明式配置）；`upload` / `generate` 由后续代码 Bean 提供。

### 本地目录图源（`adapterType=directory`）

部署到服务器后，把运营自有/已授权的壁纸目录挂载到服务器，在管理端「图源管理」新增 `directory` 图源即可扫描入库（无需重启）：

```json
{
  "name": "local-library",
  "adapterType": "directory",
  "enabled": true,
  "config": {
    "path": "/srv/wallora/library",
    "display-name": "本地壁纸库",
    "recursive": true,
    "extensions": ["jpg", "jpeg", "png", "gif"],
    "category-from-folder": true,
    "default-category": "featured",
    "tags": ["style:插画"],
    "author": "本地素材",
    "license": "自有版权或已获授权（本地目录）",
    "redistributable": true,
    "attribution-required": false,
    "auto-publish": true,
    "max-scan": 5000,
    "sync": { "enabled": true, "limit": 20 }
  }
}
```

最简配置只需 `{"path": "/srv/wallora/library"}`。字段说明：

| 字段                      | 默认值                                | 说明                                                                                                                                                                                    |
| ------------------------- | ------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `path`（必填）            | —                                     | 服务器上的扫描根目录（绝对路径，或相对服务进程工作目录）；保存时校验目录存在可读                                                                                                        |
| `recursive`               | `true`                                | 是否递归扫描子目录（不跟随符号链接，跳过隐藏目录、`@eaDir`、`__MACOSX`）                                                                                                                |
| `extensions`              | `["jpg","jpeg","png","gif"]`          | 仅支持 JDK 可解码的图片后缀，其余格式入库会失败                                                                                                                                         |
| `category-from-folder`    | `true`                                | 一级子目录名作为分类 `slug`（须与管理端已有分类 slug 一致，否则不归类）                                                                                                                 |
| `default-category`        | 无                                    | 根目录散图/无法取到分类时的兜底分类 slug                                                                                                                                                |
| `cms_tags`                | `[]`                                  | 追加到所有图片的标签，格式 `"type:name"`（`style`/`subject`/`color`/`place`）或纯名称（默认 `subject`）                                                                                 |
| `author`                  | `本地素材`                            | 默认作者（manifest 条目可覆盖）                                                                                                                                                         |
| `license` / `license-url` | `自有版权或已获授权（本地目录）` / 无 | 许可快照（仅展示与举证，权限判断看权力位）                                                                                                                                              |
| `redistributable`         | `true`                                | 目录视为运营自有/已授权素材；不确定权利时请显式设为 `false`（入库即 `PRIVATE`，不对外）                                                                                                 |
| `attribution-required`    | `false`                               | 是否强制展示作者                                                                                                                                                                        |
| `auto-publish`            | `true`                                | 入库即上架公开（`PUBLISHED`）；设为 `false` 时进入 `PENDING_REVIEW` 待审                                                                                                                |
| `max-scan`                | `5000`                                | 单次扫描最多枚举文件数，避免误配根目录；上限 50000                                                                                                                                      |
| `sync`                    | 不开启                                | 写块即参与定时扫描（`enabled`/`limit`/`query`），自动加载新文件；默认每 5 分钟扫描一次（`WALLORA_INGEST_SCHEDULE_INTERVAL_SECONDS`，默认 300 秒），仅当发现待处理新文件时才创建批次日志 |

**元数据取值顺序**：根目录可选 `manifest.json`（与本地开发素材同格式，按相对路径匹配）的 `title` / `category` / `cms_tags` / `author` 覆盖自动规则；未列出的文件：标题 = 去扩展名的文件名、分类 = 一级子目录名（或 `default-category`）、标签 = `cms_tags` 配置 + manifest 标签、作者 = `author`。`manifest.json` 示例：

```json
[
  {
    "file": "anime/a1.jpg",
    "title": "星海旅人",
    "category": "anime",
    "tags": ["style:动漫", "subject:少女"],
    "author": "画师A"
  }
]
```

**幂等与推进**：`external_id` = 相对扫描根目录的 POSIX 路径，与图源名组成幂等键；重复扫描/定时任务不会重复入库（重命名视为新文件）。单次发现返回全部匹配文件（上限 `max-scan`），批次 `limit` 只约束本次实际处理的新条目，已成功后自动跳过并继续处理下一批新文件；因此目录很大时多次运行/定时轮询会自动推进。

**自动监听目录（定时增量扫描）**：本地目录源在 `sync` 中设 `{ "enabled": true, "limit": 20 }` 即参与全局定时调度（`wallora.ingest.schedule`，默认 `interval-seconds=300` 即每 5 分钟、启动后 `initial-delay-seconds=60` 秒首轮，均可由环境变量 `WALLORA_INGEST_SCHEDULE_INTERVAL_SECONDS` / `WALLORA_INGEST_SCHEDULE_INITIAL_DELAY_SECONDS` 覆盖）。每个 tick 对启用的 sync 图源做一次增量扫描：发现阶段把所有候选与已成功条目比对，**只有存在待处理新文件时才创建 `trigger=schedule` 的批次并入库**，没有新增时直接跳过、不写执行日志（避免定时轮询刷屏）；新增文件按目录规则自动命名 / 归类 / 上架（`auto-publish` 默认 true）。目录内文件消失不会删除已入库图片。

### ADR-009 扩展字段（声明式 api / site）

旧配置字段保持不变，以下均可选：

| 类型   | 字段                                               | 说明                                                                                                                                                                                                                                               |
| ------ | -------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| site   | `headers`                                          | 附加请求头（如 `Cookie` / `Referer`），值支持 `${ENV}`；作用于列表、详情与图片下载，robots.txt 请求不携带                                                                                                                                          |
| site   | `pagination`                                       | `{mode: page\|offset\|next-link, start?, step?, next-selector?, next-attr?}`：`page` 用 `{page}` 递增（默认）；`offset` 用 `{offset}` 按 `step` 递增（`step` 必填，`start` 默认 0）；`next-link` 按下一页链接翻页；总页数上限仍由 `max-pages` 控制 |
| site   | `image-attrs` / `detail-image-attrs`               | 图片地址属性回退顺序（如 `["data-original","src"]`），取第一个非空                                                                                                                                                                                 |
| site   | `max-images`                                       | 每条目最多图片数（默认 1，上限 50）；大于 1 时详情页多图在 discover 阶段展开为 `链接哈希#序号` 候选                                                                                                                                                |
| site   | `login-detect-selector` / `login-error`            | 命中登录页特征即报错「登录态失效」，不再静默返回 0 条                                                                                                                                                                                              |
| site   | `extra-fields`                                     | `{键: 选择器}`，抽取来源侧属性写入 `extra`（落 `provenance.remote`）                                                                                                                                                                               |
| api    | `pagination.mode` / `cursor-param` / `cursor-path` | 支持 `page`（默认）/ `offset`（`start-page` 可 0，步长 = `default-size`）/ `cursor`（`cursor-path` 为响应 JSON 中下一页游标路径，空则停止；首轮空游标不发送参数）                                                                                  |
| api    | `fields.images-path` / `fields.image-item-path`    | 多图数组路径与元素内 URL 路径，展开为 `{externalId}#{序号}` 候选（序号从 1 开始）；与 `image-url` 至少配一个                                                                                                                                       |
| api    | `fields.extra`                                     | `{键: JSON 路径}`，写入 `extra`（落 `provenance.remote`）                                                                                                                                                                                          |
| api    | 模板变量                                           | 新增 `{offset}`、`{cursor}`；`body` 字符串同样解析 `${ENV}`；HTTP 429 按 `Retry-After` 退避重试（上限 10s），其余 4xx 不重试                                                                                                                       |
| 选择器 | `xpath:` / `css:` 前缀                             | 所有 site 选择器字段默认 CSS，`xpath:` 前缀切换 XPath，`css:` 等价默认                                                                                                                                                                             |

### 单文件图源预设（ADR-009）

- 内置预设扫描 `classpath:ingest/presets/**`，外部预设扫描配置项 `wallora.ingest.preset-dirs`（环境变量 `WALLORA_INGEST_PRESET_DIRS`，可配多个目录）；递归读取 `.yaml` / `.yml` / `.json`，跳过 `.` 与 `_` 开头的文件。
- 一个文件一个图源：顶层 `type: api | html | directory`（`html` 与 `site` 等价，注册为 `adapterType=site`），其余字段与 `sources.config` 完全同构，严格解析未知键报错；密钥只写 `${ENV}`，未设置加载即失败。
- 优先级：库内配置 > 外部预设 > YAML（`wallora.ingest.sites/apis`）> 内置预设 > 代码 Bean；外部预设与内置预设同名时外部覆盖内置，同级重名直接启动失败。
- 内置示例：`presets/html/tieba.yaml`（`redistributable=false`，入库即 `PRIVATE`）。

### `PUT /api/admin/sources/{id}`

字段为 `null` 表示保持不变：

```json
{ "enabled": false }
```

修改 `config` 时必须是完整合法配置；保存成功后适配器注册表立即刷新，无需重启。

## 入库校验组件

### `GET /api/admin/ingest/checks`

返回全部校验组件：元数据（key/名称/描述/是否 mandatory/参数定义）+ 当前生效值（enabled/params）+ 默认值（defaults）。

```json
{
  "code": 0,
  "data": [
    {
      "key": "min-long-side",
      "name": "最小长边",
      "description": "长边低于阈值拒绝入库；做 1080p 派生建议 ≥ 1200",
      "mandatory": false,
      "enabled": true,
      "params": { "min-long-side": 1200 },
      "defaults": { "min-long-side": 1200 },
      "paramDefs": [
        {
          "name": "min-long-side",
          "type": "int",
          "defaultValue": 1200,
          "min": 1,
          "max": null
        }
      ],
      "updatedAt": null
    }
  ]
}
```

- 组件清单（v1）：`rights-present`（权利位检查）、`dimensions-valid`（尺寸合法性）为入库前置条件，mandatory=true 不可停用；`min-long-side`、`min-aspect-ratio`、`file-size` 可停用、可配参数。
- 生效优先级：库内 `ingest_check_configs` 行 > 组件默认值（绑定 yml `wallora.ingest.*`）。

### `PUT /api/admin/ingest/checks/{key}`

```json
{ "enabled": false }
```

```json
{ "params": { "min-long-side": 960, "min-aspect-ratio": 0.8 } }
```

- 字段为 `null`（缺省）表示保持不变；`params` 一旦提供即**整体替换**：必须是该组件全部定义参数的完整合法集合，类型/范围/缺参都会 400 且不落库。
- 只传 `enabled`（行内开关场景）不触发参数校验。
- mandatory 组件传 `enabled=false` → 400。未知 key → 400。
- 保存后立即生效，无需重启。

## 采集任务

### `GET /api/admin/ingest/tasks`

返回全部采集任务（按创建倒序），附带图源 / 分类名称与最近一次执行摘要 `lastRun`：

```json
{
  "code": 0,
  "data": [
    {
      "id": 1,
      "name": "动漫分类采集",
      "sourceId": 2,
      "sourceName": "cleveland",
      "query": "",
      "categoryId": 5,
      "categorySlug": "anime",
      "categoryName": "动漫",
      "maxItems": 20,
      "enabled": true,
      "lastRunAt": "2026-12-22T11:20:00+08:00",
      "lastBatchId": 61,
      "lastRun": {
        "batchId": 61,
        "source": "cleveland",
        "discovered": 20,
        "stored": 18,
        "skipped": 2,
        "failed": 0
      },
      "createdAt": "2026-12-22T11:10:00+08:00",
      "updatedAt": "2026-12-22T11:20:00+08:00"
    }
  ]
}
```

- 任务字段：`name`、`source`（图源名，落库为 `sourceId`）、`query`、`categorySlug`（落库为 `categoryId`）、`maxItems`（1–100，缺省 20）、`enabled`。
- 图源必须已注册适配器且启用（否则 400 / 409 `INGEST_SOURCE_DISABLED`）；分类必须存在且 `active`（否则 400）。
- `maxItems` 越界自动钳制到 `[1, 100]`；`query` 为空且指定分类时，执行期回退该分类的 `search_keyword`（为空回退 `slug`）。
- 从未执行的任务 `lastRunAt` / `lastBatchId` / `lastRun` 缺省；图源被删除后 `sourceName` 缺省（仍显示 `sourceId`）。

### `POST /api/admin/ingest/tasks`（201）

```json
{
  "name": "动漫分类采集",
  "source": "cleveland",
  "query": "",
  "categorySlug": "anime",
  "maxItems": 20,
  "enabled": true
}
```

`name` 必填（去除首尾空白后非空，≤120 字符）；`categorySlug` / `maxItems` / `enabled` 可省略。权限 `ingest:run`。

### `PUT /api/admin/ingest/tasks/{id}`

字段缺省（`null`）表示保持不变；`categorySlug` 传空串 `""` 表示清空归入分类。任务不存在 → 404。权限 `ingest:run`。

### `DELETE /api/admin/ingest/tasks/{id}`

删除任务定义；历史执行日志（批次）保留，其 `taskId` 仍指向已删除任务（`taskName` 为空）。权限 `ingest:run`。

### `POST /api/admin/ingest/tasks/{id}/run`

同步执行任务：按任务保存的图源 / 检索词 / 分类 / 最多处理条数跑一次采集，生成关联该任务的执行日志，并回写 `lastRunAt` 与 `lastBatchId`；返回本次批次摘要（结构同 `/runs`）。任务停用 → 400；图源停用 → 409；图源未注册 → 400；上游发现或取图失败 → 502。权限 `ingest:run`。

## 采集

### `POST /api/admin/ingest/runs`

```json
{ "source": "pixabay", "query": "landscape", "limit": 20 }
```

**运行采集（同步执行）**：先自动创建一条采集任务（名称缺省为 `图源 · 检索词/全量 · MM-dd HH:mm`），再执行（`limit` 缺省 20，钳制到 100）并返回对账摘要；因此每次「运行采集」都会在任务列表留下任务，并生成一条关联该任务的执行日志（`ingest_batches.task_id`）：

```json
{
  "code": 0,
  "data": {
    "batchId": 6,
    "source": "cleveland-decl",
    "discovered": 2,
    "stored": 1,
    "skipped": 0,
    "failed": 1
  }
}
```

**按分类采集**：传 `categorySlug` 且不传 `query`（或 `query` 为空）时，服务端取该分类的 `search_keyword`（未配置则回退 `slug`）作为检索词，并把新入库图片的 `category_id` 归入该分类：

```json
{ "source": "pixabay", "categorySlug": "cute", "limit": 2 }
```

批次 `params.query` 记录实际使用的检索词，`params.categoryId` 记录归档分类；分类不存在返回 `400`。分类的增改查见 `docs/api/categories-and-tags.md`（`/api/admin/categories`）。

错误映射：图源未注册 / 参数不合法 → 400；图源停用 → 409；上游发现或取图失败 → 502（`INGEST_ADAPTER_FAILED`）。

### `GET /api/admin/ingest/batches`

最近 50 条执行日志（批次）：`id`、`taskId`、`taskName`、`sourceId`、`trigger`、`params`、`startedAt`、`finishedAt`、`discovered`、`fetched`、`published`、`skipped`、`failed`。`taskId` / `taskName` 仅在任务执行（含 `/runs` 自动建任务）时存在；定时、推送等无任务批次为空（任务被删除后 `taskName` 为空，`taskId` 仍保留）。

### `GET /api/admin/ingest/batches/{id}/items`

该批次逐条状态：`externalId`、`stage`、`status`、`attempts`、`lastError`、`rawKey`、`updatedAt`，并附上 `/admin` 页面展示采集结果所需字段：`title`（已入库图片标题或归一化快照标题）、`imageId`（对应 `images.id`）、`thumbnailUrl`（由当前存储提供方现算的签名缩略图地址，未成功入库为 `null`）。

### 采集任务页（管理端 `/ingest/batches`）

管理端分「任务列表」与「执行日志」两个视图：

- **任务列表**（默认）：顶部统计卡展示任务数 / 执行日志数 / 累计入库 / 失败条目；右上角「新建任务」打开弹窗（任务名称、图源、检索词、归入分类、最多处理、启用）；每行可切换启停、点「执行」同步跑一次并自动打开「采集结果」抽屉（上方缩略图墙 + 下方逐条处理日志）、点「日志」切到执行日志并按该任务过滤、点「编辑 / 删除」维护任务定义。
- **运行采集**：上方卡片保留「选择图源 → 输入关键词 / 可选归入分类 → 最多处理 → 运行采集」的快速流程；点击后自动创建任务（`图源 · 检索词/全量 · 时间`）并执行，同样生成关联执行日志。
- **执行日志**：每次执行任务 / 运行采集 / 定时 / 推送生成的批次记录，可按任务（含「未关联任务」）与图源筛选，查看发现 / 入库 / 跳过 / 失败数量、起止时间与采集结果；列表 10s 自动刷新。

### `POST /api/admin/push`（`ingest:run`）

Chrome 扩展等客户端的 Push 推送通道（ADR-009）：把页面中勾选的图片 URL 或上传字节入队到 `ingest_push_inbox`，立即触发一次 `chrome-push` 采集批次并返回摘要。入库图片权利位为 `unknown()`（即 `PRIVATE`），`source=chrome-push`，`provenance.via=push`。

请求体两种形态：

- `application/json`（URL 模式）：

```json
{
  "items": [
    {
      "originalUrl": "https://img.example.test/a.png",
      "pageUrl": "https://site.example.test/p/1",
      "pageTitle": "页面标题",
      "alt": "图片描述",
      "naturalWidth": 1200,
      "naturalHeight": 1800,
      "referrer": "https://site.example.test/p/1",
      "capturedAt": "2026-12-22T10:00:00Z",
      "extensionVersion": "0.1.0"
    }
  ]
}
```

- `multipart/form-data`（bytes + URL 混合）：`manifest` part 为同上的 JSON；可选文件 part `file0`、`file1`… 与 `items` 下标对应（有文件的条目为 bytes 模式，其余为 URL 模式，由服务端带 `Referer: pageUrl` 下载）。

响应：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "received": 1,
    "queued": 1,
    "duplicates": 0,
    "batch": {
      "batchId": 12,
      "source": "chrome-push",
      "discovered": 1,
      "stored": 1,
      "skipped": 0,
      "failed": 0
    },
    "failures": []
  }
}
```

- 校验：单次 1–200 条；`originalUrl` / `pageUrl` 仅支持 `http(s)`；bytes 与 `originalUrl` 至少一个；超限返回 400。
- 幂等键：bytes 模式 = 文件内容 SHA-256；URL 模式 = `SHA-256(pageUrl + "\n" + originalUrl)`；重复推送计入 `duplicates` 不再入队。全部条目均为重复时仍记录一条 `skipped` 批次并输出 INFO 日志，便于管理端核对推送记录。
- 状态：取图成功即标记 `processed` 并删除暂存对象（后续分辨率/比例校验失败不回重试，结果见批次 `failed` 与逐条 `lastError`；`failures` 返回本次批次的失败条目原因，供客户端展示）；取图网络失败保留 `pending` 并记 `last_error`，下次 `chrome-push` 批次重试；**再次推送 `pending` 且带 `last_error` 的同一幂等键会覆盖参数/暂存字节、清空错误并重新入队重试**；已处理但图片未落库的条目同样重新入队；排队中尚未失败的条目与已成功入库的才计入 `duplicates`。
- 暂存对象：bytes 模式的暂存 key 为 `push/staging/{sha256}`，位于 `StorageService` 根目录（本地模式为 `wallora.storage.local-root` / `WALLORA_STORAGE_ROOT` 下的 `push/staging/`，切到 S3 后写入对象存储）；暂存文件在收件箱条目处理成功的事务提交后删除，避免回滚后出现「pending 但暂存缺失」；缺失暂存文件的 `pending` 条目会记录失败原因并标记处理，避免阻塞队首。
- CORS：服务端 `allowedOriginPatterns` 包含 `chrome-extension://*`，允许扩展直接调用管理端推送接口。
- 单文件上限 25MB、单请求 256MB（`spring.servlet.multipart`）；推送批次 `limit` 上限取 `wallora.ingest.max-pushing-count`（默认 **200**，可用 `WALLORA_INGEST_MAX_PUSHING_COUNT` 覆盖），单批次最多处理的待处理条目数同此上限。
- 并行处理：同一批次内的条目由工作线程池并行处理（取图 / 元信息 / 落库），并发数取 `wallora.ingest.worker-threads`（环境变量 `WALLORA_INGEST_WORKERS`，默认 **4**，范围 1–16，建议不超过数据库连接池大小）；每条候选独立事务，单条失败不影响其他条目。派生图（缩略图 / 模糊占位）在图片事务提交后由后台线程池异步生成（`wallora.ingest.derivative-threads` / `WALLORA_INGEST_DERIVATIVE_THREADS`，默认 2），因此推送/采集接口不再等待逐张整图解码，生成完成后公开接口自动出现缩略图字段。
- 配套 Chrome 扩展位于 `apps/chrome-extension/`（加载方式与操作说明见其 README）：扩展每点击一次「推送到 Wallora」发送**一个** multipart 请求（全部勾选项放入同一 `manifest`，非每图一请求），单批最多 200 张；右键单图为只含 1 条的同类请求。

## 配置字段速查（完整说明见方案 6.2.1 / 6.2.2）

| 片段 | api 型                                                                                                   | site 型                                                                                              | directory 型                                                                                   |
| ---- | -------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- |
| 地址 | `base-url` + `path` + `params`                                                                           | `list-url-template`（`{query}` / `{page}`）                                                          | `path`（服务器目录）+ `recursive`/`extensions`                                                 |
| 请求 | `method`（GET/POST）、`headers`、`body`、`pagination`                                                    | `user-agent`、`delay-ms`、robots 自动守卫                                                            | 无网络请求，本地读文件                                                                         |
| 解析 | `items-path`、`fields.*`（点路径 + `[n]`；支持 `images-path` 多图展开与 `extra`）                        | `item-selector`、`link-selector`、`image-selector` 等（CSS 或 `xpath:`；支持多图/属性回退/登录检测） | 文件名/一级子目录/`manifest.json` + 可选 `cms_tags`                                            |
| 许可 | `license`、`license-url`、`redistributable`、`attribution-required`、`license-field` / `license-allowed` | 同左（无 `license-field` 闸门）                                                                      | `license`、`redistributable`（默认 true）、`attribution-required`、`auto-publish`（默认 true） |
| 定时 | `sync: {query, limit, enabled}`                                                                          | 同左                                                                                                 | 同左                                                                                           |
| 密钥 | `${ENV_NAME}` 写在 `params` / `headers` / `image-headers` / `body` 值中                                  | `${ENV_NAME}` 写在 `headers` 值中（如 Cookie）                                                       | 不需密钥                                                                                       |
