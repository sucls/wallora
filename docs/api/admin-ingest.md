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
    "sync": {"query": "landscape", "limit": 20}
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

| 字段 | 默认值 | 说明 |
|---|---|---|
| `path`（必填） | — | 服务器上的扫描根目录（绝对路径，或相对服务进程工作目录）；保存时校验目录存在可读 |
| `recursive` | `true` | 是否递归扫描子目录（不跟随符号链接，跳过隐藏目录、`@eaDir`、`__MACOSX`） |
| `extensions` | `["jpg","jpeg","png","gif"]` | 仅支持 JDK 可解码的图片后缀，其余格式入库会失败 |
| `category-from-folder` | `true` | 一级子目录名作为分类 `slug`（须与管理端已有分类 slug 一致，否则不归类） |
| `default-category` | 无 | 根目录散图/无法取到分类时的兜底分类 slug |
| `cms_tags` | `[]` | 追加到所有图片的标签，格式 `"type:name"`（`style`/`subject`/`color`/`place`）或纯名称（默认 `subject`） |
| `author` | `本地素材` | 默认作者（manifest 条目可覆盖） |
| `license` / `license-url` | `自有版权或已获授权（本地目录）` / 无 | 许可快照（仅展示与举证，权限判断看权力位） |
| `redistributable` | `true` | 目录视为运营自有/已授权素材；不确定权利时请显式设为 `false`（入库即 `PRIVATE`，不对外） |
| `attribution-required` | `false` | 是否强制展示作者 |
| `auto-publish` | `true` | 入库即上架公开（`PUBLISHED`）；设为 `false` 时进入 `PENDING_REVIEW` 待审 |
| `max-scan` | `5000` | 单次扫描最多枚举文件数，避免误配根目录；上限 50000 |
| `sync` | 不开启 | 写块即参与定时扫描（`enabled`/`limit`/`query`），自动加载新文件 |

**元数据取值顺序**：根目录可选 `manifest.json`（与本地开发素材同格式，按相对路径匹配）的 `title` / `category` / `cms_tags` / `author` 覆盖自动规则；未列出的文件：标题 = 去扩展名的文件名、分类 = 一级子目录名（或 `default-category`）、标签 = `cms_tags` 配置 + manifest 标签、作者 = `author`。`manifest.json` 示例：

```json
[
  { "file": "anime/a1.jpg", "title": "星海旅人", "category": "anime",
    "tags": ["style:动漫", "subject:少女"], "author": "画师A" }
]
```

**幂等与推进**：`external_id` = 相对扫描根目录的 POSIX 路径，与图源名组成幂等键；重复扫描/定时任务不会重复入库（重命名视为新文件）。单次发现返回全部匹配文件（上限 `max-scan`），批次 `limit` 只约束本次实际处理的新条目，已成功后自动跳过并继续处理下一批新文件；因此目录很大时多次运行/定时轮询会自动推进。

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
        { "name": "min-long-side", "type": "int", "defaultValue": 1200, "min": 1, "max": null }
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

## 采集

### `POST /api/admin/ingest/runs`

```json
{ "source": "pixabay", "query": "landscape", "limit": 20 }
```

同步执行一次批次（`limit` 缺省 20，钳制到 100），返回对账摘要：

**按分类采集**：传 `categorySlug` 且不传 `query`（或 `query` 为空）时，服务端取该分类的 `search_keyword`（未配置则回退 `slug`）作为检索词，并把新入库图片的 `category_id` 归入该分类：

```json
{ "source": "pixabay", "categorySlug": "cute", "limit": 2 }
```

批次 `params.query` 记录实际使用的检索词，`params.categoryId` 记录归档分类；分类不存在返回 `400`。分类的增改查见 `docs/api/categories-and-tags.md`（`/api/admin/categories`）。

```json
{ "code": 0, "data": { "batchId": 6, "source": "cleveland-decl", "discovered": 2, "stored": 1, "skipped": 0, "failed": 1 } }
```

错误映射：图源未注册 / 参数不合法 → 400；图源停用 → 409；上游发现或取图失败 → 502（`INGEST_ADAPTER_FAILED`）。

### `GET /api/admin/ingest/batches`

最近 50 个批次：`id`、`sourceId`、`trigger`、`params`、`startedAt`、`finishedAt`、`discovered`、`fetched`、`published`、`skipped`、`failed`。

### `GET /api/admin/ingest/batches/{id}/items`

该批次逐条状态：`externalId`、`stage`、`status`、`attempts`、`lastError`、`rawKey`、`updatedAt`，并附上 `/admin` 页面展示采集结果所需字段：`title`（已入库图片标题或归一化快照标题）、`imageId`（对应 `images.id`）、`thumbnailUrl`（由当前存储提供方现算的签名缩略图地址，未成功入库为 `null`）。

### 采集任务页（管理端 `/ingest/batches`）

管理端按「选择图源 → 输入关键词 / 可选归入分类 → 运行采集 → 查看采集结果与日志」组织：运行成功后自动打开「采集结果」抽屉，上方展示本次采集到的图片缩略图墙（点击打开原图），下方为逐条处理日志（阶段/状态/尝试次数/失败原因）；采集日志表支持按图源筛选并 10s 自动刷新。

## 配置字段速查（完整说明见方案 6.2.1 / 6.2.2）

| 片段 | api 型 | site 型 | directory 型 |
|---|---|---|---|
| 地址 | `base-url` + `path` + `params` | `list-url-template`（`{query}` / `{page}`） | `path`（服务器目录）+ `recursive`/`extensions` |
| 请求 | `method`（GET/POST）、`headers`、`body`、`pagination` | `user-agent`、`delay-ms`、robots 自动守卫 | 无网络请求，本地读文件 |
| 解析 | `items-path`、`fields.*`（点路径 + `[n]`） | `item-selector`、`link-selector`、`image-selector` 等 CSS 选择器 | 文件名/一级子目录/`manifest.json` + 可选 `cms_tags` |
| 许可 | `license`、`license-url`、`redistributable`、`attribution-required`、`license-field` / `license-allowed` | 同左（无 `license-field` 闸门） | `license`、`redistributable`（默认 true）、`attribution-required`、`auto-publish`（默认 true） |
| 定时 | `sync: {query, limit, enabled}` | 同左 | 同左 |
| 密钥 | `${ENV_NAME}` 写在 `params` / `headers` / `image-headers` 值中 | 不需密钥 | 不需密钥 |
