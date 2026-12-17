# ADR-001：声明式适配器与「YAML + 数据库」双配置来源

- 状态：已采纳
- 日期：2026-12-15
- 相关章节：方案 6.2 / 6.2.1 / 6.2.2

## 背景

1. 采集适配器的差异主要体现在「怎么发请求、怎么解析响应、权利位怎么判定」。站点型已用 `SiteProfile` 声明式配置覆盖；API 型此前只有 Cleveland / NASA / Met 三个专用类，每接一个常规 JSON 接口都要写一个 Java 类。
2. 配置此前只来自 YAML，新增或调整图源必须改配置并重启；运营期在线上调参、临时接一个 CC0 源缺少低风险通道。
3. 排查中发现 `@ConfigurationProperties(prefix = "wallora.ingest.sites")` 绑定到 `SiteProfiles(List<SiteProfile> sites)` 时，实际属性路径是 `wallora.ingest.sites.sites`，YAML 中按文档书写的 `wallora.ingest.sites` 从未生效（测试通过只因空列表是合法回退）。

## 决策

1. **声明式 API 适配器**：新增 `ApiProfile` + `DeclarativeApiAdapter`，把 HTTP 请求（method、baseUrl + path、params、headers、POST body、页码分页）与 JSON 解析（itemsPath、字段路径、数组下标、许可闸门）收进配置；需要签名算法、OAuth 或游标递推的接口仍写专用类。
2. **两种配置来源同构**：YAML（`wallora.ingest.sites` / `wallora.ingest.apis`）与数据库 `sources.config`（jsonb，kebab-case 键名一致）共用同一套记录类型与校验规则（`AdapterConfigParser` 严格反序列化，未知键报错）。
3. **三层合并与优先级**：库内配置 > YAML > 代码 Bean。Bean 与 YAML 严格模式（重名启动即失败）；库内配置为覆盖型（同名覆盖、新名追加、单行无效跳过并记警告，原默认定义继续生效）。
4. **端口倒置**：`ingest` 定义端口 `AdapterDefinitionProvider`；YAML 来源在 `ingest` 内实现，数据库来源由 `pipeline` 实现（读取 `ingest_sources` 表），注册表通过 Spring 注入合并，`ingest` 不反向依赖 `pipeline` 或持久层。
5. **热刷新**：注册表快照不可变，读路径无锁；图源管理服务写入成功后调用 `reload()` 原子替换快照；启动时预热一次让无效 YAML 尽早暴露。
6. **修复绑定**：以 `DeclarativeSources(@ConfigurationProperties(prefix = "wallora.ingest"))` 同时绑定 `sites` 与 `apis`，与 pipeline 的 `IngestProperties`（同前缀的 `min-long-side` 等）共存，并加绑定回归测试。

## 后果

- 正面：常规 CC0 JSON 源接入成本从「写类 + 发版」降为「一段配置」；运营期可在管理端增改图源并即时生效；无效库配置不会破坏已有图源；密钥只以 `${ENV}` 引用出现在配置中。
- 代价：`sources.config` 成为可被运营修改的「代码化配置」，需接受「库内覆盖」语义并在管理端提示当前定义来源；声明式适配器只覆盖常见 REST/JSON 形态，特殊接口仍需专用类；注册表刷新为主从单实例内存态，多实例部署时需改为共享存储触发或定时拉取（首版单机部署不受影响）。

## 未采纳的替代方案

- 把数据库来源实现放进 `ingest` 模块：会让 `ingest` 依赖 JPA/`ingest_sources` 表，破坏模块边界，故用端口倒置。
- 库内配置只增不改 / 只作为 YAML 的镜像：无法满足「不重启调参」，且同名冲突规则更复杂。
- 用脚本引擎（JS/Groovy）表达解析逻辑：灵活但引入执行安全与调试成本，超出当前需要。

## 追加：声明式本地目录源（v1.4.25）

- 新增第三类声明式适配器 `directory`（`DirectoryProfile` + `DirectoryAdapter` + `DirectoryAdapterFactory`），配置存于 `sources.config`，管理端新增/修改即时生效：`path` 目录扫描、`recursive`/`extensions` 过滤、一级子目录映射分类 slug、可选根目录 `manifest.json` 覆盖 title/category/tags/author、`cms_tags` 配置追加、`auto-publish` 与权利位控制公开状态。
- 幂等键 `(source, external_id=相对路径)`；单次发现返回目录内全部匹配文件（`max-scan` 上限），管道 `limit` 改为约束“本次实际处理的新条目”，已成功条目跳过不占配额，因此重复扫描或 `sync` 定时轮询可持续推进新文件而不重复入库。
- `IngestPipeline` 增分类线索解析（`categoryHint` → 启用分类 slug）与 `IngestAdapter.autoPublish()`；仅目录源可声明自动上架，API/站点仍保持待审或私有。
- `SourceAdminService` 与 `DbAdapterDefinitionProvider` 增加 directory 分支；保存前校验路径存在、manifest 可解析；OpenAPI 的 `adapterType` 枚举与管理端模板同步加入 `directory`。
