# 管理端接口：图片库与标签管理

> 所有响应统一外壳 `{ "code": 0, "message": "ok", "data": ... }`；需要管理员令牌 `Authorization: Bearer <accessToken>` 且 `role=admin`（无令牌 401、非管理员 403）。
> 约定：数据库只存 object key，图片地址由 `StorageService` 现算（本地 `/files/**?exp=&sig=`，切换 `s3` 后为预签名直连）。

## 图片库

### `GET /api/admin/images`

全状态图片分页列表（含待审 / 私有 / 未分类 / 无标签）。

| 参数            | 说明                                                                              |
| --------------- | --------------------------------------------------------------------------------- |
| `q`             | 标题 / 作者 / 来源 / 外部 ID 模糊匹配                                             |
| `status`        | `pending_review` / `published` / `rejected` / `disabled` / `private`              |
| `visibility`    | `public` / `private`                                                              |
| `source`        | 图源标识，如 `local-ai` / `unsplash`                                              |
| `categoryId`    | 分类 ID（传一级类目会包含其下所有二级分类）                                       |
| `tagId`         | 标签 ID                                                                           |
| `untagged`      | `true` 只看没有任何标签的图片                                                     |
| `uncategorized` | `true` 只看未归类图片                                                             |
| `page` / `size` | 默认 `1` / `48`，`size` 最大 200（管理端下拉可选 24 / 48 / 96 / 200，并记忆选择） |

返回 `{ items, total, page, size }`，每项含 `id, title, author, width, height, ratio, dominantColor, categoryId, categoryName, categorySlug, source, externalId, license, status, visibility, createdAt, fetchedAt, tags[], imageUrl`。

### `GET /api/admin/images/stats`

```json
{
  "total": 77,
  "published": 69,
  "pending": 2,
  "rejected": 0,
  "disabled": 0,
  "privateCount": 6,
  "untagged": 8,
  "uncategorized": 6,
  "sources": [
    { "source": "local-ai", "count": 69 },
    { "source": "pixabay", "count": 4 }
  ]
}
```

### `GET /api/admin/images/title-suggestion`

随机命名建议：由可插拔提供方（默认 `lexicon`，即数据库命名词库）生成候选标题，只返回建议、不落库，确认后再走 `PATCH /api/admin/images/{id}` 保存。服务层会重试并避开当前标题与库中已存在标题（`existsByTitle`）。

| 参数           | 说明                                                                           |
| -------------- | ------------------------------------------------------------------------------ |
| `imageId`      | 可选；传入后自动带出图片分类、当前标题与原图 key（供后续 AI/第三方按图取名）   |
| `categoryId`   | 分类 ID（优先级高于图片自身分类与 `categorySlug`）；解析其 slug 与名称匹配主题 |
| `categorySlug` | 分类 slug（未传 `categoryId` 且无图片分类时使用），如 `anime` / `cute`         |
| `exclude`      | 当前标题；未传且传了 `imageId` 时取图片标题；不会原样返回同一个名字            |

```json
{
  "title": "糯米汽水",
  "categorySlug": "cute",
  "theme": "cute",
  "provider": "lexicon"
}
```

主题匹配规则（按优先级，命中的主题都必须启用且有可用词条）：

1. **直属分类绑定**：图片所属分类在 `cms_title_theme_categories` 中绑定了主题（一个分类可绑多个主题，此时按图片标签命中分挑选，未命中取排序靠前的主题）；
2. **父级类目绑定**：直属分类未绑定时，看其一级类目是否绑定了主题（同样支持多个主题按标签挑选）；
3. **标签加权匹配**：图片当前标签与 `cms_title_theme_tags` 中主题关联标签求交，按标签类型计分（`style`/`subject` = 3、`place` = 2、`color` = 1），得分最高的可用主题胜出（并列取主题排序靠前者）；
4. **历史别名规则**：分类 slug 精确等于主题键 → 最长别名匹配 slug 片段 / 中文分类名；
5. **默认主题** `featured`。

标题由「修饰意象 `prefix` + 主体名词 `suffix`」拼接，或按主题的独立标题概率（默认 14%）直接取 `standalone` 独立标题。词库已从代码迁到数据库（见下节），管理端详情抽屉「随机命名」按钮传入 `imageId` 调用本接口（服务端自动读取图片分类、父级类目与标签），结果填入输入框后可继续修改再保存；响应中的 `theme` 为命中主题、`matchedBy` 为命中方式（`category` / `parent-category` / `tag` / `legacy` / `fallback`）。

### 命名词库管理端接口（`/api/admin/title-lexicon`）

词库表：`cms_title_themes` / `cms_title_terms` / `cms_title_theme_aliases`（V5 迁入 7 个主题、323 个词条、38 个别名），以及 V14 新增的匹配规则表 `cms_title_theme_categories`（主题 ↔ 分类，可绑定一级类目或二级分类）与 `cms_title_theme_tags`（主题 ↔ 标签）。任何写操作后缓存失效，重新构建词库快照，立即作用于随机命名。

| 方法与路径                          | 说明                                                                                                                                                           |
| ----------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `GET /themes`                       | 主题列表（含启用词条计数 `prefixCount/suffixCount/standaloneCount`、别名 `aliases`、关联分类 `cms_categories`（含 `root`/`parentName`）与关联标签 `cms_tags`） |
| `POST /themes`                      | 新增主题 `{ themeKey, name, standalonePercent?, enabled?, sort? }`；主题键 2~32 位小写字母/数字/`-`/`_`                                                        |
| `PUT /themes/{themeKey}`            | 改名称、独立标题概率（0~100）、启用状态                                                                                                                        |
| `PUT /themes/{themeKey}/categories` | 整体替换关联分类 `{ categoryIds: [...] }`（可传一级类目或二级分类 ID；空数组解除全部关联；不存在的 ID 返回 400）；返回更新后的主题                             |
| `PUT /themes/{themeKey}/tags`       | 整体替换关联标签 `{ tagIds: [...] }`（空数组解除全部关联；不存在的 ID 返回 400）；返回更新后的主题                                                             |
| `GET /terms?themeKey=&kind=&q=`     | 词条列表，`kind ∈ prefix                                                                                                                                       | suffix | standalone`，可按主题、类型、关键词筛选 |
| `POST /terms`                       | 新增词条 `{ themeKey, kind, term }`；同主题同类型不可重复                                                                                                      |
| `PUT /terms/{id}`                   | 改词条文本或启用状态 `{ term?, enabled? }`                                                                                                                     |
| `DELETE /terms/{id}`                | 删除词条                                                                                                                                                       |
| `POST /aliases`                     | 新增别名 `{ themeKey, alias }`（小写存储、全局唯一）                                                                                                           |
| `DELETE /aliases/{id}`              | 删除别名                                                                                                                                                       |
| `GET /preview?themeKey=&count=`     | 按当前词库即时预览候选标题（`count` 1~10，默认 5；允许预览已停用主题）；不落库                                                                                 |
| `GET /providers`                    | 当前生效与可用提供方：`{ "active": "lexicon", "available": ["lexicon"] }`                                                                                      |

**后续扩展（第三方 API / 按图 AI 取名）**：新增 Spring Bean 实现 `TitleSuggestionProvider`（`key()` + `suggest(TitleSuggestionContext, maxCandidates)`），通过 `wallora.title-suggestion.provider`（环境变量 `WALLORA_TITLE_PROVIDER`，默认 `lexicon`）切换；上下文已包含 `imageId / imageKey / categoryId / parentCategoryId / categorySlug / categoryName / tagIds / excludeTitle`，配置值未注册时会自动回落到 `lexicon`。详见 `docs/architecture/ADR-007-title-lexicon-and-provider-spi.md`。

### `GET /api/admin/images/{id}`

完整属性 + 标签 + **规则标签建议** `suggestions: [{ name, type, reason }]` + `imageUrl` / `downloadUrl`。属性包含采集溯源与元信息字段（ADR-009）：`provenance`（采集方式与来源扩展属性 `remote`）、`originalKey`、`originalUrl`（原图下载地址）、`contentType`（魔数探测的真实 MIME）、`fileSize`、`sha256`（原图内容哈希）、`imageMeta`（`format` / EXIF/IPTC/XMP 全量目录 `directories` / `xmp`，`extract-gps=true` 时含 `gps`）。

标签建议为可解释的确定性规则（后续可替换为 CLIP / 大模型，接口不变）：

- 主色：`dominantColor` 与内置色表做欧氏距离最近匹配，建议 `color:<色名>`，理由「主色 #hex 接近…」；
- 标题：中英文关键词词典（如 星空 / 夜 / 海 / 猫 / 少女 / 插画 / 水彩 / 极简 / forest / city…），建议对应 `style` / `subject` / `place` 标签；
- 分类：`anime → style:动漫`、`3d → style:3D`、`cg → style:CG`；
- 自动排除图片已有标签（按名称去重），最多 8 条。

### `PATCH /api/admin/images/{id}`

请求体字段全部可选，仅处理传入的字段：

```json
{
  "title": "新标题",
  "categoryId": 8,
  "clearCategory": false,
  "visibility": "public",
  "statusAction": "publish",
  "reason": "驳回/下架原因",
  "addTags": ["style:插画", "少女"],
  "removeTagIds": [3]
}
```

规则：

- 状态机：`任意非上架态 → publish` 直接上架（不因原状态或权利位阻断，原为私有会同步设为公开）；`pending_review → reject` 必须给原因；`published → disable`；`rejected/disabled → resubmit` 回到待审；
- 可见性：`private` 立即进入 `PRIVATE` 并从公开列表消失；转 `public` 直接生效（不因权利位阻断），从私有恢复时回到待审；权利位与跳过待审的风险由管理端以提示（弹窗/警告）告知操作者；
- 分类：只能归入启用的二级分类；`clearCategory:true` 清空为未分类；
- 打标：`"type:name"`（type ∈ `style|subject|color|place`，省略类型默认 `subject`），标签不存在时自动创建，来源记为 `manual`。

### `DELETE /api/admin/images/{id}`（`images:write`）

物理删除单张图片。关联数据由数据库外键处理：`cms_image_tags` / `cms_favorites` / `cms_collection_items` / `cms_image_files` / `cms_review_logs` / `cms_home_hero_slots` 级联删除，`collections.cover_image_id` / `download_logs.image_id` / `analytics_events.image_id` 置空（V12 迁移）。原图与派生图（`thumb-960.jpg` / `blur.jpg`，以及历史遗留的 `preview.jpg`）对象文件由接入层在事务提交后通过存储服务删除（本地磁盘或 S3 兼容对象存储），失败仅记录告警。删除后图片不可恢复，再次访问返回 `404`。

### 派生图（缩略图 / 模糊占位）

每张图片入库提交后，由后台线程池（`wallora.ingest.derivative-threads`，默认 2）异步生成派生文件并登记在 `cms_image_files`（`image_id` + `variant` + `format` 唯一）：`thumb`（最长边 960，JPEG，文件名 `thumb-960.jpg`，避免客户端旧磁盘缓存命中 480 版低清图）、`blur`（最长边 20，极小 JPEG，接口内联为 `blurDataUrl`）；原图 key 不变，派生文件与原图同目录（`thumb-960.jpg` / `blur.jpg`）。原图同时承担详情 / 全屏 / 下载，不再生成 1280 的 `preview` 档（`V25__drop_preview_variant.sql` 清理历史 `preview` 记录）。输出派生图统一编码为 JPEG；原图解码支持 JPEG / PNG / GIF / BMP / WebP（TwelveMonkeys `imageio-webp 3.12.0` 纯 Java 解码）以及 AVIF（`ImageDerivativeDecoder` 回退调用外部 `ffmpeg` 转 PNG）。`ffmpeg` 路径由 `wallora.image.ffmpeg-path`（环境变量 `WALLORA_IMAGE_FFMPEG`，默认 `ffmpeg`）配置，超时由 `wallora.image.ffmpeg-timeout-seconds`（默认 30 秒）控制；未安装 ffmpeg 时仅 AVIF 等 ImageIO 不识别的格式派生失败并记录告警，接口派生字段为 `null`，客户端回退原图。

`POST /api/admin/images/derivatives/backfill?force=false`（需 `images:write`）：为历史图片或后台生成失败/应用异常退出遗留的图片补齐派生文件，幂等可重跑；返回 `{ images, generated, skipped, failed }`。已登记且文件存在则跳过，文件缺失时重新生成并刷新记录；`force=true` 时忽略已存在文件、按当前规格强制重生成，并清理同目录被替换的旧 key 文件（如旧版 `thumb.jpg`）。升级解码能力后，可执行一次 `backfill`（不带 `force`）为历史 WebP / AVIF 图片补齐缺失的缩略图与模糊占位。

### `POST /api/admin/images/batch`

按 ID 或按筛选条件批量执行。`ids` 优先；未传 `ids` 时使用 `source / q / status / visibility / categoryId / tagId / untagged / uncategorized` 过滤（最多 5000 张）。

```json
{
  "ids": [12, 13],
  "source": "unsplash",
  "action": "setVisibility",
  "targetVisibility": "private",
  "targetCategoryId": 8,
  "clearCategory": false,
  "tags": ["style:插画"],
  "tagIds": [3],
  "reason": "管理员下架"
}
```

`action` 支持：`setVisibility`、`setCategory`、`addTags`、`removeTags`、`publish`、`reject`、`disable`、`resubmit`、`delete`（物理删除所选或筛选出的图片，同样清理关联与原图对象文件）。

返回 `{ affected, failed, failures[], warnings[] }`：逐条容错，单个失败不中断整批（最多各返回 20 条明细）。`failures` 为未生效项（如重复驳回缺原因、下架非已上架图片）；`warnings` 为已生效但需留意的提示（权利位不支持对外分发仍公开/上架、跳过待审直接上架、私有上架同步公开）。

**典型场景（按图源统一设置状态）**：

```json
{
  "source": "pixabay",
  "action": "setVisibility",
  "targetVisibility": "private"
}
```

只传 `source + action` 即可作用于该图源下全部图片，不受当前分页与筛选影响。

## 标签管理

受控词表：标签 `type` 必须存在于**可维护的标签类型字典** `cms_tag_types`（`V23__tag_types.sql` 初始化，内置 `style` 风格 / `subject` 主体 / `color` 颜色 / `place` 地点），管理端可新增自定义类型并调整名称、颜色、命名匹配权重与排序。

默认词表由迁移 `V13__expand_categories_and_tags.sql` 初始化：共 **102** 个词条（`style` 25、`subject` 41、`color` 16、`place` 20）。分类树现为 **9** 个一级类目 + **47** 个二级分类（`V22__anime_category.sql` 新增「二次元」大类，把原「插画与动漫」下动漫/可爱/插画/古风/像素迁入并补充 Cosplay/洛丽塔/美少女/JK制服/汉服/游戏CG；`V24` 清理已无子分类与图片的空大类「插画与动漫」）。每个二级分类都带采集检索词 `search_keyword`；新增分类若暂未配置同 slug 的命名主题，随机命名会回退到默认主题（featured）。

| 方法     | 路径                          | 说明                                                                                       |
| -------- | ----------------------------- | ------------------------------------------------------------------------------------------ |
| `GET`    | `/api/admin/tags?type=&q=`    | 标签列表，`imageCount` 统计全部图片（含未上架/私有）；`type` 为标签类型编码                |
| `POST`   | `/api/admin/tags`             | 新增 `{ name, type }`；类型必须存在于标签类型字典，同名同类型已存在返回 400                |
| `PUT`    | `/api/admin/tags/{id}`        | 改名或改类型（类型存在性与同名校验）                                                       |
| `DELETE` | `/api/admin/tags/{id}`        | 删除标签并解除所有图片关联（不删图片）                                                     |
| `GET`    | `/api/admin/tag-types`        | 标签类型列表（按 `sort` 升序，含各类型下标签数 `tagCount`）                                |
| `POST`   | `/api/admin/tag-types`        | 新增类型 `{ code, label, color, weight, sort }`；`code` 小写字母开头、≤16 位、创建后不可改 |
| `PUT`    | `/api/admin/tag-types/{code}` | 修改名称/颜色/命名权重（1–20）/排序                                                        |
| `DELETE` | `/api/admin/tag-types/{code}` | 删除类型；内置 4 类不可删，类型下仍有标签不可删                                            |

标签类型说明：

- `weight`：命名词库随机取名时，该类型标签命中主题关联标签的计分权重（内置 `style/subject=3`、`place=2`、`color=1`），由 `TitleLexiconService` 读取字典实时生效；
- `color`：管理端展示色（antd Tag 预设色名或自定义值）；
- 自动打标/智能标签建议依赖内置 4 类，因此 `style/subject/color/place` 不可删除；入库解析 `type:name` 时仅识别已维护的类型编码，否则整段作为 `subject` 标签名。

## 首屏精选

首页首屏展示的精选图片（最多 10 张），存于 `cms_home_hero_slots`（`image_id` 主键、`sort_order` 升序）。
需 `home:manage` 权限点；`GET /api/admin/home-hero`、`PUT /api/admin/home-hero`。

- `GET` 返回 `{ auto, maxSlots, pcSlots, items[] }`：`maxSlots=10` 为最多可配置张数，`pcSlots=3` 为门户 PC 首屏展示槽位数；`auto=true` 表示尚未人工配置，`items` 为最新上架 3 张的预览；否则 `items` 为已配置图片（按顺序）。每项含 `id, title, author, width, height, status, visibility, imageUrl`。
- `PUT` 请求体 `{ "imageIds": [2, 5, 7] }`：按顺序保存（最多 10 张），只允许「已上架 + 公开可见」的图片（否则 `400`）；重复或超过 10 张返回 `400`；传空数组 `{ "imageIds": [] }` 清空配置、恢复自动模式。返回保存后的同上结构。
- 展示规则：门户 PC 首页首屏版式固定 3 个槽位，只取列表前 3 张；APP 首页「编辑精选」横向条展示全部已配置图片。
- 公开端 `GET /api/v1/home-hero` 返回按配置顺序的全部生效图片卡片数组（最多 10 张，与 `GET /api/v1/images` 的 item 同结构）：过滤掉已下架/私有图片；不足 3 张时用最新上架公开图片补齐到 3 张（PC 端自行只取前 3 张）。

## 投稿审核队列（V28）

管理端「内容管理 → 投稿审核」页，复用 `images:write` 权限点。

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/admin/submissions?status=` | 投稿列表；`status` 可选 `PENDING` / `APPROVED` / `REJECTED` / `REVOKED` |
| `POST` | `/api/admin/submissions/{id}/approve` | 可选 `{ "categoryId": 11, "title": "修正标题" }`；创建公开图片并事务提交后触发 `thumb` + `blur` 派生 |
| `POST` | `/api/admin/submissions/{id}/reject` | 可选 `{ "reason": "…" }`；驳回并删除存储对象 |
| `POST` | `/api/admin/submissions/{id}/takedown` | 可选 `{ "reason": "…" }`；仅已通过投稿可下架，停用关联公开图片 |

`SubmissionView` 字段：`id, userId, title, categoryId, notes, fileSize, contentType, sha256, width, height, status, imageId, reviewReason, previewUrl, createdAt, reviewedAt`。状态不符返回 `42201`，投稿不存在返回 `404`。

## 权限与边界

- 仅 `api` 层控制器可访问这些接口；首屏精选通过 `HomeHeroService` 读取/写入槽位并校验图片状态；`AdminImageService` 负责状态迁移、筛选与规则推荐，实体状态不得绕过领域方法；
- 公开接口（`/api/v1/images`、`/api/v1/images/{id}`、收藏）只返回 `status=published && visibility=public` 的图片；权利位不再做硬过滤，是否公开/上架由管理端决定并提示风险（入库时仍默认把不可分发素材置为私有归档）。
