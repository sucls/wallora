# ADR-007：标题命名从硬编码迁移到数据库词库，并预留提供方 SPI

- 状态：已采纳
- 日期：2026-12-16

## 背景

- v1.4.30 的「随机命名」把七个分类主题（anime / 3d / cg / modern / cute / costume / featured）的修饰意象、主体名词、独立短标题、别名匹配规则全部写在 `ImageTitleGenerator` 的 Java 静态数组里；
- 运营想换一批流行词或微调某个分类的词汇，需要改代码、重新打包发版；
- 后续希望接入第三方命名 API，或根据图片内容调用 AI / 视觉模型取标题，接口与前端不应随之重写。

## 决策

### 1. 词库入库（Flyway V5 / V6）

- `cms_title_themes`（`theme_key` 主键、`name`、`standalone_percent`、`enabled`、`sort`）：命名主题，对应分类氛围；
- `cms_title_terms`（`theme_key`、`kind ∈ prefix|suffix|standalone`、`term`、`enabled`，`(theme_key, kind, term)` 唯一）：氛围词条；
- `cms_title_theme_aliases`（`theme_key`、`alias` 全局唯一）：分类 slug 片段或中文分类名包含别名即命中主题，按最长别名优先；
- V5 迁入原硬编码的 7 个主题、323 个词条与 38 个别名；V6 把 `standalone_percent` 调为 `integer` 以匹配 JPA `int` 映射（`dl-auto=validate`）；
- 代码中删除 `ImageTitleGenerator`（不再内置词表），生成规则留在纯内存模型 `TitleLexicon`：slug 精确等于主题键 → 最长别名匹配 → 默认主题 `featured`（需启用且词条可用）；只消费启用主题下启用的词条。

### 2. 服务与缓存

- `TitleLexiconService`：首次取名时从数据库加载主题/词条/别名构建 `TitleLexicon` 不可变快照并缓存（`volatile` + 双重检查），任何管理端写操作后 `invalidate()`，下次取名按最新词库重建；
- 同时提供管理端 CRUD 与预览：主题新增/更新、词条增改删、别名增删、`preview(themeKey, count)` 即时生成 1~10 个不重复候选（允许预览已停用主题以方便调词）；
- 词库为空或全部停用时返回 `BAD_REQUEST`，明确提示先去「命名词库」维护，而不是静默回退到代码词表。

### 3. 提供方 SPI（为第三方 API / AI 取名预留）

- `TitleSuggestionProvider`：`key()` + `suggest(TitleSuggestionContext, maxCandidates)`，单次可返回多个候选；
- `TitleSuggestionContext` 含 `imageId / imageKey / categoryId / categorySlug / categoryName / excludeTitle`：管理端从图片详情发起命名时传 `imageId`，服务层自动补齐图片原图 key、分类与当前标题，AI/第三方按图取名可直接使用；
- 默认实现 `LexiconTitleSuggestionProvider`（key=`lexicon`）读数据库词库；
- `TitleSuggestionService` 按 `wallora.title-suggestion.provider`（默认 `lexicon`）选择提供方，统一做「避开当前标题 + `existsByTitle` 库内去重」筛选；
- 以后新增 `remote-api` / `vision-ai` 提供方只需新增一个 Spring Bean 实现接口并切换配置，控制器、OpenAPI 契约与前端调用不变；未注册时自动回落到 `lexicon`。

### 4. 接口与前端

- 新增 `AdminTitleLexiconController`：`/api/admin/title-lexicon/{themes,terms,aliases,preview,providers}`（契约写入 `openapi.yaml` 并重生成 `api-types.ts`）；
- `GET /api/admin/images/title-suggestion` 增加可选 `imageId`，响应增加 `provider`；
- 管理端新增「命名词库」页（`/content/title-lexicon`，菜单 10 项）：主题卡片条（含停用态与独立概率）、词条表（搜索 / 类型分段 / 启用开关 / 编辑删除）、主题设置抽屉（名称、独立概率、启用、别名增删）、新增主题与新增词条抽屉、取名预览弹窗（可换批）；
- 图片详情「随机命名」改为传 `imageId`；文案从「按分类氛围词库」更新为可按提供方取值。

## 影响

- 新增 3 张表（共 25 张）与 2 个 Flyway 迁移（V5 词库种子、V6 列类型修正）；
- 数据库改动后立即生效（缓存失效重建），无需重启；无新外部依赖；
- 后续扩展点明确：新提供方实现 `TitleSuggestionProvider`，配置 `WALLORA_TITLE_PROVIDER`；AI 按图取名所需图片定位信息已在上下文中；
- 测试：删除旧的 `ImageTitleGeneratorTest` / `AdminImageService` 取名测试，新增 `TitleLexiconTest`、`TitleLexiconServiceTest`、`TitleSuggestionServiceTest`（含自定义 `vision-ai` 提供方与降级回落断言），`mvn test` 266 项全绿；管理端 `npm run build` 与 `smoke:ui`（新增命名词库页主题卡、预览取名、新增并清理词条断言）通过、控制台零错误；文档同步 `docs/api/admin-content.md`、admin-web README、根 README 与方案版本表。

## 追加（v1.4.36）：主题与分类/标签的显式匹配

- 新增 `cms_title_theme_categories`（主题 ↔ 分类，`category_id` 可指向一级类目或二级分类，V14 迁移按旧 slug/别名结果回填 14 条）与 `cms_title_theme_tags`（主题 ↔ 标签，按受控标签回填 7 个主题共 81 条）；
- `TitleLexicon.resolve(...)` 解析顺序：**直属分类绑定 → 父级类目绑定 → 标签加权匹配 → 历史 slug/别名 → 默认主题 featured**；分类可绑定多个主题，此时按标签命中分挑选、未命中取排序靠前的可用主题；标签权重 `style`/`subject`=3、`place`=2、`color`=1，并列取主题排序靠前者；
- `TitleSuggestionContext` 新增 `parentCategoryId` 与 `tagIds`（服务层通过 `TagService.tagsOfImage` 读取），`TitleSuggestionProvider.Candidate` 与建议响应新增 `matchedBy`（`category` / `parent-category` / `tag` / `legacy` / `fallback`），管理端随机命名提示会展示命中主题与方式；
- 管理端新增 `PUT /api/admin/title-lexicon/themes/{themeKey}/categories` 与 `PUT .../tags`（整体替换绑定集合），主题设置抽屉提供「关联分类」TreeSelect（可勾选大类或小类）与「关联标签」（按类型分组多选），主题卡片展示关联数量；写操作仍通过 `invalidate()` 即时生效。
