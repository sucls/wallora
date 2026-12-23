# Wallora 文档中心

壁纸图片应用（Android 优先 / PC Web / 管理端），项目代号 **Wallora**。本目录是项目文档的唯一事实来源。

## 推荐阅读顺序

1. [产品与开发方案](./product/plan.md) —— 产品定位、商业判断、功能清单、数据模型、技术选型与开发计划
2. [架构总览](./architecture/overview.md) —— 系统全景图、模块依赖图、部署拓扑与数据模型（Mermaid 图）
3. [核心流程图](./architecture/flows.md) —— 鉴权、采集入库、标题命名、存储切换、图片删除、前台访问（Mermaid 图）
4. [ADR 决策记录](./architecture/overview.md#决策记录adr) —— 10 份关键架构决策的背景与取舍
5. [API 契约](./api/) —— 各接口域的请求 / 响应说明，配合 `contracts/openapi.yaml`
6. [变更记录](./CHANGELOG.md) —— 版本里程碑
7. [移动端真机联调指南](./development/mobile-debugging.md) —— USB `adb reverse`、地址注入、真机验证命令与排障
8. [日志与异常规范](./development/logging-and-errors.md) —— 日志级别 / 请求 ID 链路 / trace 排查、错误码与模块异常工具类

## 文档地图

| 路径                                                                     | 内容                                                                          |
| ------------------------------------------------------------------------ | ----------------------------------------------------------------------------- |
| [product/plan.md](./product/plan.md)                                     | 产品与开发方案（v1.4.49，唯一开发依据；文末含下一阶段迭代计划）               |
| [product/categories.md](./product/categories.md)                         | 分类树（9 类目 + 41 分类）与标签词表（102 个）                                |
| [product/reference-sites.md](./product/reference-sites.md)               | 素材来源与参考站点（含合规提示）                                              |
| [architecture/overview.md](./architecture/overview.md)                   | 系统架构图、模块边界、部署拓扑、数据模型 ER                                   |
| [architecture/flows.md](./architecture/flows.md)                         | 核心业务流程图（6 张 Mermaid 图）                                             |
| [development/mobile-debugging.md](./development/mobile-debugging.md)     | 安卓端真机联调：USB 反向映射原理、后端地址注入、验证命令、常见问题与安全边界  |
| [development/logging-and-errors.md](./development/logging-and-errors.md) | 日志规范（级别 / 请求链路 / trace 排查）与异常体系（错误码 / 模块异常工具类） |
| [architecture/ADR-001 ~ 011](./architecture/overview.md#决策记录adr)     | 架构决策记录（含 ADR-010 应用发布后台化、ADR-011 个人访问凭证）                                     |
| [api/public-content.md](./api/public-content.md)                         | 公开内容：图片列表 / 详情 / 分类 / 标签 / 首屏精选 / 收藏 / 翻看 / 用户投稿   |
| [api/auth.md](./api/auth.md)                                             | 登录注册、游客设备、刷新、当前身份、注销                                      |
| [api/admin-content.md](./api/admin-content.md)                           | 图片库、分类、标签、命名词库、首屏精选、投稿审核                              |
| [api/admin-ingest.md](./api/admin-ingest.md)                             | 图源、采集任务、批次、校验组件                                                |
| [api/admin-system.md](./api/admin-system.md)                             | 用户与角色、存储管理、系统接口                                                |
| [api/categories-and-tags.md](./api/categories-and-tags.md)               | 分类与标签接口补充说明                                                        |
| [../apps/chrome-extension/README.md](../apps/chrome-extension/README.md) | Chrome 图片采集扩展：安装、设置、扫描筛选、站点规则与推送限制                 |
| [CHANGELOG.md](./CHANGELOG.md)                                           | 版本变更记录（里程碑）                                                        |

## 当前状态（2026-12-23）

**已完成**

- 服务端（Spring Boot 4.2 / JDK 17，8 个模块 + `apps/server`）：账号 / JWT / RBAC、内容库（分类 / 标签 / 图片 / 合集 / 收藏 / 翻看反馈与偏好 / UGC 投稿）、命名词库 + 分类 / 标签匹配、S3 兼容存储在线切换与同步、声明式图源（API / 站点 / 目录 / 单文件预设）+ 定时采集 + 入库校验组件链、首屏精选配置、应用版本发布后台化（ADR-010）
- 采集扩展（ADR-009）：图片元信息落库（EXIF/IPTC/XMP/ICC、原始 URL、真实 MIME、SHA-256）、Push 通道（`POST /api/admin/push` + `ingest_push_inbox` + `chrome-push` 适配器，支持 bytes/URL 两种取图与幂等重试）、图源官网维护（`homepage_url`）；派生图（thumb 960 / blur 20）支持 WebP 与 AVIF 源图解码（WebP 内置 TwelveMonkeys，AVIF 回退 `ffmpeg`）
- 数据库：Flyway **V1–V28** 全部应用，按模块统一前缀（`sys_` / `cms_` / `stat_` / `quota_` / `ingest_` / `storage_settings`）；包含 ADR-009 的 V16–V21 元信息字段、摘要修正、平台源预置、推送收件箱、采集任务与图源官网迁移、V26 应用发布、V27 翻看反馈与偏好、V28 用户投稿
- 管理端（React 19 + antd 6）：14 项菜单（工作台、图片库、分类、标签、命名词库、首屏精选、投稿审核、图源、采集任务、校验组件、用户、角色、存储、应用发布）
- 用户端（React 19 + Vite 8）：首页极光瀑布、探索、详情灯箱（含沉浸式看图：全屏、F 切换、←/→ 切换、缩放拖拽、Esc 分层退出）、收藏、登录注册、**幻映秀场 17 幕**
- Chrome 扩展（`apps/chrome-extension`，Manifest V3，当前 0.5.16）：支持侧边栏 / 浮动面板切换、顶部「功能说明」悬浮介绍、从顶部自动分段滚动扫描懒加载图片、长页「继续」接续扫描、手动滚动后「从此处扫」（适配无限滚动刷新续采）、尺寸/类型/布局/网址筛选与多种布局、清除筛选并恢复默认布局、清除扫描结果后从空列表重新开始、悬停打开/本地下载、批量保存到本地与推送到 Wallora（单次提交一个 multipart 请求，单批上限 200 张，推送后自动取消成功项勾选并保留失败项）、右键单图推送及多站点原图地址升级规则
- 安卓端（Flutter 3.50 / Dart 3.14，`apps/mobile`）：首页瀑布流与类目筛选、分类页与「大类 → 小类」二级筛选、搜索、详情与全屏查看器、收藏、登录注册、游客态、保存到相册、设为壁纸；**「翻看」页签（卡片堆叠、右滑喜欢自动收藏、左滑不喜欢、撤回、偏好权重）与「上传共享 / 我的投稿」**（选图、授权声明、状态列表与撤回）；个人中心头像、设置页与默认全屏悬浮毛玻璃导航；`flutter analyze` 零问题、`flutter test` 29 项通过；支持运行时修改服务端地址与设置页检查更新（原生下载并调起安装）；最新后台发布 0.1.9+10
- 质量：`mvn test` 455 项（0 失败 / 0 错误，7 项 live 跳过，含 ArchUnit）；两端 `npm run build` 通过；Playwright UI 冒烟通过（用户端 80 项、管理端含投稿审核与应用发布、零控制台错误）

**本机环境**

- 数据库：本机 PostgreSQL 12（`localhost:5432`，由 Docker PG 16 → 5433 迁移而来，33 张表行数校验一致）；Redis 本机常驻（应用暂未使用）
- 端口段 `17000–17099`：服务端 `17080`；管理端 dev `17000`；用户端 dev `17001`；局域网备用网关 `17088`；对外统一走 nginx 80 端口 `/wallora/` 前缀映射
- 局域网入口：nginx 80 `/wallora/` → 后端 `17080`（`conf/nginx.conf` 已收敛为纯反代、不再托管 APK 静态目录，需管理员 `Restart-Service nginx` 生效）；管理员操作前或无管理员权限时可用 `17088` 备用网关（`tools/wallora-lan-gateway.cmd`，手机上填 `http://电脑IP:17088/wallora`）

**未完成 / 后续**

**近期计划（v1.4.49，2026-12-22 拟定，2026-12-23 已按 3 → 1 → 2 全部完成）**——详见 `product/plan.md` 文末「下一阶段迭代计划 · v1.4.49」：

1. ~~**应用发布后台化**~~ **已完成（ADR-010 / V26）**：APK 版本与发布记录入库，管理端上传 / 发布 / 下线 / 回滚，清单与安装包由后端动态下发；nginx 退回公共服务入口，只保留 `/wallora/` 一条代理，清单与 APK 统一经该前缀反代；
2. ~~**PC 用户端沉浸式看图**~~ **已完成**：灯箱内开关式沉浸模式（全屏、信息栏自动隐藏、←/→ 切换同列表相邻图、滚轮/双击缩放、拖拽平移、F 切换、Esc 分层退出）；
3. ~~**移动端多样化看图**~~ **已完成（V27）**：探探式「翻看」页签（卡片堆叠、右滑喜欢自动收藏、左滑不喜欢、撤回、偏好权重，游客按 `deviceFp` 隔离）；
4. ~~**用户上传共享（UGC 投稿）**~~ **已完成（V28）**：登录用户选图投稿、先审后发、每日 5 张 / 20MB / 600px 限制、SHA-256 去重、EXIF/GPS 不公开、管理端投稿审核与下架。

**下一阶段目标（建议优先级，历史排期）**

1. **P0 安卓端体验闭环**：缩略图 / 原图两档分离（列表 `thumbUrl`、详情与下载直接用原图）+ 图片磁盘缓存与离线浏览（LRU + 容量上限，清缓存不误删头像 / 背景图），解决列表加载慢；收藏页 4 种基础查看样式（双列瀑布、三列网格、单列大图、沉浸轮播）；新增「翻看」页签（探探式左右滑：右滑喜欢并收藏、左滑不喜欢、撤回、偏好入库，见 `docs/product/plan.md` v1.4.48）。
2. **P0 服务端内容闭环**：管理端审核队列页面（通过 / 驳回 / 下架 + `cms_review_logs`）与批量审核；Worker 派生管线（1080p / 缩略图 / WebP / AVIF、EXIF 清洗），Web 与移动端切到派生图；V16 `cms_swipe_feedbacks` 与 `/api/v1/swipe/feed|feedback`；`/files/**` 流式下发、分级签名 TTL 与防盗链细化；下载配额扣减与 `stat_download_logs` 联动（含安卓端 1080p / 原图下载进度）。
3. **P1 运营与治理**：专题 / 合集编排与首页运营位；CLIP 自动打标、相似图去重；工作台趋势图表；采集失败条目重跑 / 批量重跑、进行中日志 SSE；操作审计日志（`sys_audit_logs`）与按钮级权限。
4. **P1 交付与可观测**：nginx / Vite 端口与路径配置模板入 `deploy/`（不依赖本机 nginx 安装目录）；HTTPS 域名、正式 release 签名与发版流水线（CI：`mvn test` + 两端 `npm run build` + `flutter analyze/test/build apk`）；健康检查、结构化日志与 PostgreSQL 备份恢复演练。
5. **P2 合规与上架**：隐私政策 / 用户协议、账号注销闭环、内容举报与版权投诉入口、APP 备案与软著材料、应用商店上架材料；阶段 5 付费权益仍不提前实现。

**原待办清单（保留跟踪）**

- 审核队列页面（管理端通过 / 驳回 / 下架与 `cms_review_logs` 接口）
- 下载配额扣减与 `stat_download_logs` 联动
- worker 派生管线（裁切 / WebP / AVIF / EXIF 清洗）、CLIP 自动打标、专题页
- 阶段 0 商务 / 资质：审美样张验证、软件著作权申请、华为 / 小米商店资质核实

## 文档约定

1. **单一事实来源**：方案、架构、流程、API 均以本目录为准；草稿与个人笔记不提交。
2. 影响架构、数据模型、授权边界或权限点的改动，先补 `architecture/ADR-*.md` 再改代码。
3. 过程材料（任务计划、评审草稿、临时分析）不长期留在仓库；需要时回看 git 历史。
4. 版本号写在 `product/plan.md` 第 3 行；文件不带版本号。
5. API 变更同步更新 `contracts/openapi.yaml` 并用 `npm run gen:api` 重新生成前端类型。

## 合规底线（不可协商）

内容底座只能是：**CC0 / 公有领域、自有 AI 生成、UGC 授权、商业采购授权**。

**不得**将 Unsplash / Pexels / Pixabay 的图片作为本应用公开内容源——三家条款均禁止在壁纸平台再分发，与是否收费无关。受限来源仅可作为 `redistributable=false` 的内部参考图源（入库即 `PRIVATE`）。
