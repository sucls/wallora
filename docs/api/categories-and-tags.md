# 分类、检索关键词与标签

## 1. 分类模型（两级：类目 → 分类）

- 表 `cms_categories`：`parent_id` 为空是一级「类目」，非空是二级「分类」；`search_keyword` 为外部图源检索词。
- 仅支持两级：上级必须是一级类目；已有子分类的类目不能再挂到上级。
- 公开 `GET /api/v1/categories` 返回分类树；父级 `imageCount` = 自身 + 直接子分类的已上架公开图片数。
- 公开 `GET /api/v1/images?category=<slug>`：传一级类目 slug 时会同时匹配其直接子分类的图片。
- 当前首版种子（Flyway V3）：`插画与动漫`（动漫 / 可爱）、`三维与概念`（3D / CG）、`现代与精选`（现代 / 精选）。

## 2. 管理端分类接口（需 admin）

- `GET /api/admin/categories`：全部分类（含 `parentId`、`sort`、`status`、`searchKeyword`、直属图片数 `imageCount`）。
- `POST /api/admin/categories`（201）：创建；`name`、`slug` 必填，`parentId` 可空，`sort` 默认 0，`searchKeyword` 可空。
- `PUT /api/admin/categories/{id}`：更新同字段（`slug` 唯一；违反两级约束或上级不存在返回 400；id 不存在 404）。

```json
{
  "name": "动漫",
  "slug": "anime",
  "parentId": 7,
  "sort": 0,
  "searchKeyword": "anime"
}
```

校验规则：`slug` 匹配 `^[a-z0-9][a-z0-9-]{1,62}$` 且唯一；`name` ≤ 64；`searchKeyword` ≤ 128；`parentId` 指向的分类必须存在、启用且为一级类目。

管理端页面：`/content/categories`（分类管理，两级树 + 新增/编辑抽屉）。

## 3. 按分类关键词采集

`POST /api/admin/ingest/runs` 增加可选 `categorySlug`：

```json
{ "source": "pixabay", "categorySlug": "cute", "limit": 2 }
```

- 未传 `query` 时，使用分类的 `searchKeyword`；未配置则回退 `slug`。
- 批次 `params` 记录实际 `query` 与 `categoryId`；新入库图片 `category_id` 写入该分类。
- 声明式 API / 站点适配器的 URL 模板使用 `{query}` 占位符即可统一消费该关键词（如 Pexels API 的 `query={query}`、站点模板 `.../search/{query}/`）。

## 4. 标签

- 表：`cms_tags(id, name, type, parent_id)`、`cms_image_tags(image_id, tag_id, confidence, origin)`、`cms_tag_types(code, label, color, weight, sort)`；标签类型为可维护字典（内置 `style | subject | color | place`，管理端 `/api/admin/tag-types` 增改）。
- 入库格式（`NormalizedItem.tags` 或本地种子 `cms_tags`）：`"type:name"`，未带前缀默认 `subject`；名称 ≤ 64，重复自动去重，标签按 `(name, type)` 复用。
- 公开接口：
  - `GET /api/v1/tags`：全部标签 + 已上架公开图片数（`[{id, name, type, imageCount}]`）。
  - `GET /api/v1/images?tag=<标签名>`：按标签精确筛选，可与 `category`、`q` 组合。
  - `GET /api/v1/images/{id}`：详情新增 `tags: [{id, name, type}]`。
- 本地种子 `local-ai` 的 69 张图默认挂 `style:<分类名>` 标签（如 `style:动漫`），用于本地演示灯箱标签与筛选。
- 本轮未做：站点选择器提取标签、后台手工打标页面、CLIP 自动打标（后续接 worker 时写入同一接口即可）。

## 5. Pexels / StockSnap 实测结论

| 站点 | 实测结果（2026-12-15） | 处理 |
|---|---|---|
| `https://www.pexels.com/zh-cn/search/{query}/` | 页面被 Cloudflare 403 挑战页拦截（浏览器 UA / 机器人 UA / 直连与代理一致）；官方 API `https://api.pexels.com/v1/search` 可达（缺 Key 返回 401） | 走官方 API（`adapter_type=api`），待提供免费 Pexels API Key 后入库实测；`redistributable=false`，入库即 PRIVATE |
| `https://stocksnap.io/search/{query}` | 页面与内部 JSON 接口均被 Cloudflare 403 拦截；站点许可为 CC0 | 暂缓，不做 HTML 抓取；如需接入可换可访问的 CC0 源 |

Pexels 官方 API 声明式配置模板（取得 API Key 后用 `POST /api/admin/sources` 写入，`config.name=pexels`）：

```json
{
  "name": "pexels",
  "display-name": "Pexels",
  "base-url": "https://api.pexels.com",
  "path": "/v1/search",
  "method": "GET",
  "params": { "query": "{query}", "page": "{page}", "per_page": "{pageSize}", "orientation": "portrait" },
  "headers": { "Authorization": "${PEXELS_API_KEY}" },
  "pagination": { "page-param": "page", "size-param": "per_page", "start-page": 1, "default-size": 20, "max-pages": 5 },
  "items-path": "photos",
  "fields": {
    "external-id": "id",
    "image-url": ["src.original", "src.large2x", "src.large"],
    "title": "alt",
    "author": "photographer",
    "source-page": "url"
  },
  "license": "Pexels License",
  "license-url": "https://www.pexels.com/license/",
  "redistributable": false,
  "attribution-required": false,
  "category-hint": "pexels",
  "delay-ms": 1000
}
```

> 站点型适配器仍可用于能直连的 CC0/自有站点：`list-url-template` 支持 `{query}`（URL 编码）与 `{page}`，配合 `item-selector` / `link-selector` / `image-selector` 等选择器；会先过 `robots.txt` 守卫。
