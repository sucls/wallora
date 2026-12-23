# 公开内容与文件接口

C 端（portal-web）使用。**浏览、详情、文件下载无需登录**；收藏相关接口要求登录账号（游客令牌不满足）。
接口契约以 `contracts/openapi.yaml` 为准，前端类型由 `npm run gen:api` 生成。

## 1. 上架图片列表

`GET /api/v1/images?category=&q=&tag=&cursor=&size=`

| 参数 | 说明 |
|---|---|
| `category` | 分类 slug（来自 `/api/v1/categories`）；未知分类返回 `40000` |
| `q` | 标题或作者关键词（忽略大小写模糊匹配） |
| `tag` | 标签名称（精确匹配，如 `动漫`）；可与分类/关键词组合 |
| `cursor` | 上一页返回的 `nextCursor`；首页不传 |
| `size` | 页大小，1–60，默认 24 |

只返回 `status='published'` 且 `visibility='public'` 的图片，按 `id` 倒序 keyset 分页。
`category` 传一级类目 slug 时，会同时匹配其直接子分类下的图片；未知分类返回 `40000`。
每条记录包含 `imageUrl`（原图 6 小时有效签名地址，见第 4 节）、`thumbUrl`（缩略图，最长边 960，JPEG；竖图约 640×960）与 `blurDataUrl`（20px 左右的模糊占位 JPEG，内联 `data:image/jpeg;base64,...`）。未生成派生图时 `thumbUrl` / `blurDataUrl` 为 `null`，客户端回退 `imageUrl` 与主色占位。首页精选 `/api/v1/home-hero`、收藏列表 `/api/v1/favorites` 返回同样的卡片字段。

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "items": [
      {
        "id": 72,
        "title": "云端之上",
        "author": "Wallora 本地素材",
        "width": 1200,
        "height": 1600,
        "ratio": 1.3333,
        "dominantColor": "#675a61",
        "categoryId": 6,
        "imageUrl": "/files/images/local-ai/31171b95e1781155/original.jpg?exp=1797339558&sig=...",
        "thumbUrl": "/files/images/local-ai/31171b95e1781155/thumb.jpg?exp=1797339558&sig=...",
        "blurDataUrl": "data:image/jpeg;base64,/9j/4AAQ..."
      }
    ],
    "nextCursor": "71",
    "hasMore": true
  }
}
```

## 2. 图片详情

`GET /api/v1/images/{id}`

- 成功返回 `title`、`author`、`authorUrl`、`categoryId/categoryName/categorySlug`、`width/height/ratio`、
  `dominantColor`、`license`、`licenseUrl`、`source`、`sourcePage`、`attributionRequired`、`imageUrl`（原图）、
  `downloadUrl`（在原图签名地址后追加 `download=1`，服务端返回 `Content-Disposition: attachment`）、`thumbUrl`（最长边 960；详情加载原图期间作占位，原图失败时回退）、`blurDataUrl`、`cms_tags`（`[{id, name, type}]`，可为空数组）。详情大图与全屏直接使用 `imageUrl` 原图；派生字段未生成时为 `null`，客户端回退 `imageUrl`。
- 未上架 / 非公开 / 权利不可分发统一返回 `404` + `code=42002`（不暴露资源是否存在）

## 首屏精选

`GET /api/v1/home-hero`

无需登录。返回首页首屏精选的图片卡片数组（结构同第 1 节 item：`id, title, author, width, height, ratio, dominantColor, categoryId, imageUrl`）。
按管理端「首屏精选」配置顺序返回全部生效图片（最多 10 张），只包含 `published + public` 的图片；未配置、配置图片失效或不足 3 张时，自动用最新上架的公开图片补齐到 3 张。
两种端各自取用：**门户 PC 首屏只取前 3 张**（版式固定 3 个槽位）；**APP 首页横向展示全部**。

## 3. 分类

`GET /api/v1/categories`

返回两级分类树（类目 → 分类）及各自「已上架且公开」的图片数；父级 `imageCount` 已聚合子分类：

```json
{ "code": 0, "message": "ok", "data": [
  {
    "id": 7, "name": "插画与动漫", "slug": "illustration-anime",
    "imageCount": 18, "parentId": null,
    "children": [
      { "id": 1, "name": "动漫", "slug": "anime", "imageCount": 14, "parentId": 7, "children": [] },
      { "id": 5, "name": "可爱", "slug": "cute", "imageCount": 4, "parentId": 7, "children": [] }
    ]
  }
] }
```

### 标签

`GET /api/v1/tags`

返回全部标签及各自「已上架且公开」的图片数，按 `type, name` 排序：

```json
{ "code": 0, "message": "ok", "data": [
  { "id": 1, "name": "动漫", "type": "style", "imageCount": 14 }
] }
```

标签类型取自可维护的标签类型字典（内置 `style | subject | color | place`，管理端可新增自定义类型）。公开列表按标签名称筛选（`GET /api/v1/images?tag=动漫`）。

## 4. 本地存储签名文件

`GET /files/{key}?exp={unix秒}&sig={hmac}&download=1`

- `key` 为对象存储 key（如 `images/local-ai/<hash>/original.jpg`），由图片接口的 `imageUrl` 直接返回
- `sig = HMAC-SHA256(key + "|" + exp, wallora.storage.sign-secret)` 的十六进制串
- 校验失败或过期返回 `403`（`code=40300`）；`key` 含 `..` 或对象不存在返回 `404`
- 响应带 `Content-Type`、`Content-Length`、`X-Content-Type-Options: nosniff`、`Cache-Control: private, max-age=1800`
- `download=1` 时附加 `Content-Disposition: attachment; filename="wallora-original.jpg"`
- 切换 OSS 后由 CDN 直连签名地址，此接口只服务本地存储实现

## 5. 收藏（需登录账号）

所有收藏接口需 `Authorization: Bearer <accessToken>` 且令牌主体为登录用户（`userId` 非空）；
游客令牌或匿名访问返回 `401`。

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/favorites/ids` | 当前用户收藏的图片 id 列表（倒序），用于列表页标记已收藏 |
| `GET` | `/api/v1/favorites?cursor=&size=` | 收藏列表（游标为收藏记录 id），只返回仍处于上架公开状态的图片 |
| `POST` | `/api/v1/favorites/{imageId}` | 收藏图片；幂等；图片未上架返回 `404` + `42002` |
| `DELETE` | `/api/v1/favorites/{imageId}` | 取消收藏；幂等 |

## 6. 示例

```bash
# 列表
curl "http://localhost:17080/api/v1/images?size=2"

# 详情
curl "http://localhost:17080/api/v1/images/72"

# 下载原图（沿用详情返回的 downloadUrl）
curl -OJ "http://localhost:17080/files/images/local-ai/31171b95e1781155/original.jpg?exp=...&sig=...&download=1"

# 注册并收藏
TOKEN=$(curl -s -X POST http://localhost:17080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"demo@example.test","password":"demo-pass-123","nickname":"demo"}' \
  | python -c "import sys,json;print(json.load(sys.stdin)['data']['accessToken'])")
curl -X POST http://localhost:17080/api/v1/favorites/72 -H "Authorization: Bearer $TOKEN"
```

## 7. 翻看反馈与用户投稿（V27 / V28）

### 7.1 探探式「翻看」

需要游客或登录令牌（`Authorization: Bearer <accessToken>`；游客令牌通过 `POST /api/v1/auth/guest` 获取，游客偏好按 `deviceFp` 隔离）。

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/swipe/feed?cursor=&size=10` | 遍历全部公开上架图片，页内按「未反馈优先 → 分类/标签偏好权重 → ID 倒序」排序；`size` 1–20；返回 `{ items, nextCursor }`，`nextCursor=null` 时客户端回卷第一页循环浏览 |
| `POST` | `/api/v1/swipe/feedback` | `{ "imageId": 72, "action": "like"\|"dislike" }`；幂等 upsert，返回 `{ imageId, action, favorited }` |
| `DELETE` | `/api/v1/swipe/feedback/{imageId}` | 撤回反馈，反向扣减偏好；仅撤销本次 like 自动创建的收藏，不误删原有收藏 |

卡片字段与 `/api/v1/images` 一致（`id/title/author/width/height/ratio/dominantColor/categoryId/imageUrl/thumbUrl/blurDataUrl`），`imageUrl` 为原图 6 小时签名地址；移动端卡片优先加载 `thumbUrl`（960），详情点击再加载原图。偏好权重只作用于翻看队列，不影响公开列表与搜索排序。

### 7.2 用户上传共享（UGC 投稿）

**必须登录账号**（游客令牌返回 401），先审后发，默认 `PENDING` 不直接公开。

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/v1/submissions` | 我的投稿列表，含状态与审核备注 |
| `POST` | `/api/v1/submissions` | `multipart/form-data`：`file`、`title`（必填）、`categoryId`（可选）、`notes`（可选） |
| `DELETE` | `/api/v1/submissions/{id}` | 撤回待审核投稿，删除存储对象；已通过投稿不可撤回（`42201`） |

- 限制：JPEG / PNG / WebP / GIF，单张 ≤ 20 MB（`wallora.ugc.max-bytes`）、最长边 ≥ 600 px（`wallora.ugc.min-long-side`）、每日 ≤ 5 张（`wallora.ugc.daily-quota`，超出返回 `41002`）、SHA-256 去重（重复返回 `42201`）。
- 不公开 EXIF/GPS；审核通过后创建 `cms_images`（`source=ugc`、`license=UGC 用户授权`、`rights_flags.ugcAuthorized=true`），再后台派生 `thumb` + `blur`。

## 8. 本地测试素材

`LocalSeedRunner` 由 `wallora.dev.seed.enabled=true`（环境变量 `WALLORA_SEED_LOCAL_ENABLED`）开启，
默认关闭。它把 `data/seed/ai` 的本地测试图导入为已上架公开图片（来源 `local-ai`、许可 `本地测试素材（AI 生成）`、
`canRedistribute/canCommercial/canModify = true`）。仅用于本地联调，**生产禁止开启**；正式上架仍走审核流。
