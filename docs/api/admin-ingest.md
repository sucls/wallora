# 管理端接口：图源与采集（阶段 1 · 开发态）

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
      "adapterBean": "com.cycads.app.wallora.ingest.api.ClevelandAdapter",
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
- 保存前按运行时链路校验：未知键、缺 `license`、缺 `items-path`、未知模板变量、`${ENV}` 未设置、缺 `license-allowed` 等均返回 400 且不落库。
- `adapterType` 仅支持 `api` / `site`（声明式）；`upload` / `directory` / `generate` 由代码 Bean 提供。

### `PUT /api/admin/sources/{id}`

字段为 `null` 表示保持不变：

```json
{ "enabled": false }
```

修改 `config` 时必须是完整合法配置；保存成功后适配器注册表立即刷新，无需重启。

## 采集

### `POST /api/admin/ingest/runs`

```json
{ "source": "cleveland-decl", "query": "landscape", "limit": 20 }
```

同步执行一次批次（`limit` 缺省 20，钳制到 100），返回对账摘要：

```json
{ "code": 0, "data": { "batchId": 6, "source": "cleveland-decl", "discovered": 2, "stored": 1, "skipped": 0, "failed": 1 } }
```

错误映射：图源未注册 / 参数不合法 → 400；图源停用 → 409；上游发现或取图失败 → 502（`INGEST_ADAPTER_FAILED`）。

### `GET /api/admin/ingest/batches`

最近 50 个批次：`id`、`sourceId`、`trigger`、`params`、`startedAt`、`finishedAt`、`discovered`、`fetched`、`published`、`skipped`、`failed`。

### `GET /api/admin/ingest/batches/{id}/items`

该批次逐条状态：`externalId`、`stage`、`status`、`attempts`、`lastError`、`rawKey`、`updatedAt`。

## 配置字段速查（完整说明见方案 6.2.1 / 6.2.2）

| 片段 | api 型 | site 型 |
|---|---|---|
| 地址 | `base-url` + `path` + `params` | `list-url-template`（`{query}` / `{page}`） |
| 请求 | `method`（GET/POST）、`headers`、`body`、`pagination` | `user-agent`、`delay-ms`、robots 自动守卫 |
| 解析 | `items-path`、`fields.*`（点路径 + `[n]`） | `item-selector`、`link-selector`、`image-selector` 等 CSS 选择器 |
| 许可 | `license`、`license-url`、`redistributable`、`attribution-required`、`license-field` / `license-allowed` | 同左（无 `license-field` 闸门） |
| 定时 | `sync: {query, limit, enabled}` | 同左 |
| 密钥 | `${ENV_NAME}` 写在 `params` / `headers` / `image-headers` 值中 | 不需密钥 |
