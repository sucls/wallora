# ADR-004：两级分类、分类检索关键词与受控标签

- 状态：已采纳
- 日期：2026-12-15

## 背景

用户端筛选与运营配置需要「类目 → 分类」两级导航，并希望外部图源采集时用系统分类的检索词填入 URL 模板的 `{query}`；同时图片需要可筛选的标签。数据库初版已有 `categories.parent_id`、`cms_tags`、`cms_image_tags`，但代码与接口尚未使用。

另外实测 Pexels、StockSnap 的 HTML 页面均被 Cloudflare 403 拦截（官方 API 可达、StockSnap 无公开 API），站点型 HTML 提取无法在这两个源上落地。

## 决策

1. **分类只做两级**：`categories.parent_id` 保留，服务层强制「上级必须是一级类目、已有子分类的类目不能再挂上级」；公开接口返回树，父级计数与列表查询聚合直接子分类。数据结构保留将来扩展多级的空间，但本轮不做递归。
2. **检索关键词放分类表**：新增 `categories.search_keyword`（varchar 128），每个分类一个对外检索词，缺省回退 `slug`；按分类采集时由 `IngestAdminService` 解析并传入 `IngestPipeline`，新入库图片写入目标 `category_id`。适配器只消费 `{query}`，不感知分类体系。
3. **标签是受控词表 + 关联表**：`tags.type` 限制为 `style|subject|color|place`，`TagService.attachAuto` 负责按 `(name,type)` 复用/创建并幂等写入 `cms_image_tags`。标签入口统一为 `NormalizedItem.tags`（`type:name`），后续站点提取/后台手工/CLIP 都写同一入口；本轮只实现入库与公开查询（`/api/v1/tags`、`?tag=`、详情 `cms_tags`）。
4. **Pexels 走官方 API、StockSnap 暂缓**：不绕过 Cloudflare；Pexels 使用 `adapter_type=api` 声明式配置，等待免费 API Key 后入库；Unsplash/Pixabay/Pexels 三类图库均保持 `redistributable=false`（入库即 PRIVATE，仅内部留存）。

## 后果

- 迁移 V3 种子化 3 类目 + 6 分类，既有 `local-ai` 图片的 `category_id` 无需搬迁；本地种子默认挂 `style:<分类名>` 标签。
- 公开分类接口响应结构由平铺数组变为树（新增 `parentId`、`children`，父级 `imageCount` 聚合），两端前端类型通过 OpenAPI 重新生成。
- 管理端新增 `/content/categories` 页面与 `/api/admin/categories` 接口；管理端不开放删除分类，避免图片归类悬空。
- 若后续要支持任意层级树，需要把树构建、图片查询（递归 CTE）与管理端校验一起升级，并迁移现有接口语义。
