# 变更记录（CHANGELOG）

> 只保留里程碑与对使用 / 架构有影响的变更；逐次微调的完整过程见 git 提交记录。

## 2026-12-21 · 端口段 17xxx 与 80 端口项目前缀映射

- **端口统一到 17000–17099**：后端默认端口 `8080 → 17080`（`application.yml`、`.env.example`、重建 `wallora-server.jar` 并重启）；管理端 Vite dev/preview `8000 → 17000`；用户端 `5173 → 17001`；两端代理目标改为 `http://localhost:17080`，CORS 白名单改为 `http://localhost:17001,http://localhost:17000`；smoke 脚本默认地址与各 README 同步。
- **nginx 80 端口按项目前缀映射**：`conf/nginx.conf` 80 server 新增 `/wallora/` → `http://127.0.0.1:17080/`（末尾 `/` 去除前缀，`/wallora/api/**` → `/api/**`、`/wallora/files/**` → `/files/**`）；`/wallora/` 返回服务自述 JSON；`/wallora-update/` 与 `/wallora/wallora-update/` 静态托管更新包（保留根路径兼容已安装 App）。主 nginx 以 nssm 服务运行，配置已写入并校验通过，**需管理员执行一次 `Restart-Service nginx` 生效**。
- **备用网关迁移**：原 8088 用户态备用网关迁移为 **17088**（`conf/wallora-lan.conf` + `tools/wallora-lan-gateway.cmd`），规则与 80 端口一致，同样按 `/wallora/` 前缀访问，供管理员重启 nginx 前 / 无管理员权限时使用。
- **移动端适配**：`AppConfig` 默认值改为 `http://10.0.2.2:17080`，设置页提示改为局域网 `http://电脑IP/wallora` 与 USB `http://127.0.0.1:17080`；URL 拼接本身支持基址携带路径前缀（新增单测覆盖）；更新清单推导仍取同主机 80 端口根路径，不受前缀影响。
- 文档：重写 `docs/development/mobile-debugging.md`（端口规划、80 前缀映射原理与配置、管理员生效步骤、17088 备用网关、App 地址表、USB 兜底、更新发布、排查表）；同步 root `README.md`、`docs/README.md`、`docs/architecture/overview.md`、`docs/api/*`、三端 README。
- **计划（v1.4.48）**：`docs/product/plan.md` 追加《移动端性能与浏览体验优化计划》——列表缩略图 / 详情预览图 / 原图三档分离并配磁盘缓存；收藏页 4 种基础查看样式 + 2 种轻特效；新增「翻看」探探式左右滑推荐（右滑喜欢并收藏、左滑不喜欢、撤回、V16 `cms_swipe_feedbacks` 反馈接口）。

## 2026-12-21 · 安卓端无线直连与检查更新

- **运行时服务端地址**：`AppSettings` 新增 `apiBaseUrl`（持久化到 `wallora.settings.api_base_url`，默认取 `--dart-define=WALLORA_API_BASE`），`ApiClient.baseUrl` 改为可更新，`RemoteImage` / 详情下载 / 账户页当前服务端均动态取运行时地址；设置页新增「服务端地址」编辑弹窗（校验 http/https 与主机名，保存立即生效）。
- **应用内检查更新**：设置页「服务端与更新」读取同主机标准端口（http 80 / https 443）的 `/wallora-update/latest.json`，与原生 `getAppInfo` 返回的 `versionCode` 比较；有新版本时弹窗展示版本、大小、SHA-256 与更新说明，确认后经原生 `DownloadManager` 下载 APK，完成后通过 `FileProvider` 自动调起系统安装器；新增 `REQUEST_INSTALL_PACKAGES` 权限与 `file_paths.xml`，首次无权限时跳转「安装未知应用」授权页并提示重试（`MainActivity.kt` / `NativeBridge`）。
- **更新分发工具**：新增 `tools/publish-mobile-update.mjs`，读取 `pubspec.yaml` 版本（或 `--version`），复制 APK 并生成含 `versionName / versionCode / apkUrl / size / sha256 / notes / publishedAt` 的 `latest.json`；本机静态托管在 nginx `html/wallora-update/`（不依赖后端重启）。
- **局域网访问排查**：本机以太网/WLAN 网络类别为「公用（Public）」时仅放行 `profile=private` 的防火墙规则不生效；需以管理员执行 `profile=any`（或 `public`）规则放行 TCP 8080，或通过已可达的 80 端口反向代理。
- 质量：`flutter analyze` 0 issue；`flutter test` 23 项通过（新增更新清单地址推导、版本比较、运行时地址持久化等 5 项）；`flutter build apk --debug` 成功；真机验证服务端地址运行时切换、检查更新弹窗、APK 下载完成并调起系统安装器。
- **磨砂玻璃视觉（0.1.3+4）**：底部悬浮导航改为更通透的磨砂玻璃胶囊（`BackdropFilter` 模糊 30、半透明渐变底、顶部高光、选中项细描边）；新增通用 `GlassOverlay`，瀑布流 / 编辑精选图片标题条改为磨砂玻璃浮条，卡片加细亮边，详情页「全屏」按钮改为玻璃胶囊；已重新发布 `latest.json` 指向 0.1.3 (4) APK。
- 文档补充：`docs/development/mobile-debugging.md` 增加网络类别为 Public 导致 8080 被拦的排查与 Windows 防火墙 GUI（`wf.msc`）查看 / 修改步骤、应用内更新发布流程。
- **局域网免 USB 访问排障（12-21）**：查明拔掉 USB 后 App 提示网络问题的两个原因——手机保存的「服务端地址」为 `http://127.0.0.1:8080`（依赖 `adb reverse`）且 8080 防火墙规则仅对专用网络生效；为主 nginx 80 server 增加 `/api/`、`/files/` 反代与 `/wallora-update/` 静态目录，并新增无需管理员的 8088 备用网关配置 `conf/wallora-lan.conf` 与 `tools/wallora-lan-gateway.cmd`；联调文档补充 5.4 节与故障排查条目。
- 文档：更新 `docs/development/mobile-debugging.md`（防火墙公用网络规则、无线直连、应用内更新与发布步骤）、`apps/mobile/README.md`、`docs/README.md`。

## 2026-12-21 · 安卓端大类列表小类筛选

- 分类页「浏览大类」进入 `ImageListPage` 时传入该大类的二级分类（`subCategories`），列表顶部新增横向小类筛选条：「全部」+ 各小类（含图片数），点击小类按该分类重新分页加载并滚动回顶部；用请求序号丢弃过期响应，避免快速切换时旧结果覆盖；小类无图时提示「这个小类下还没有图片」。从「风格随选」细分类卡片进入时不显示筛选条。
- 质量：`flutter analyze` 0 issue；`flutter test` 18 项通过；`flutter build apk --debug` 成功并真机验证大类「插画与动漫」→ 小类「动漫 14 / 可爱 4」过滤正常。
- 文档：新增《移动端（安卓）真机联调指南》`docs/development/mobile-debugging.md`（USB `adb reverse` 原理、地址注入、安装启动、截图与控件定位、常见问题排查、安全边界），并在 `docs/README.md`、`apps/mobile/README.md` 建立索引与链接。

## 2026-12-21 · 安卓端主题个性化与全屏悬浮导航

- **设置页**（`features/settings/settings_page.dart`）：主题模式（跟随系统 / 亮色 / 暗色）；背景主题支持默认、纯色（10 色）、渐变（9 组）、自选图片（相册选图、旋转 90° 步进、模糊 0–24、遮罩 0–85%）；浅色纯色 / 渐变背景自动切换浅色界面（`effectiveBrightness`），图片背景按界面明暗叠加柔化遮罩；全屏悬浮导航开关；缓存统计（内存 + 临时目录）与一键清除。
- **全局外观**（`app/background.dart`、`app/theme.dart`、`core/settings/app_settings.dart`）：新增 `WalloraPalette` ThemeExtension 与明暗双套配色，各页面去除硬编码色；`AppBackground` 统一绘制背景层与状态栏 / 导航栏明暗；设置经 `SettingsScope` + SharedPreferences 持久化。
- **全屏悬浮导航**（`app/root_shell.dart`）：默认内容延伸到屏幕底部，发现 / 分类 / 收藏 / 我的以毛玻璃胶囊悬浮显示（`BackdropFilter` + 选中高亮胶囊），可切换回经典底部导航栏；各标签页预留底部悬浮空间。
- **用户头像**：个人中心点击头像弹出底部菜单，可从相册选图（原生降采样压缩存应用私有目录 `files/user_media`）或移除，显示在个人中心渐变卡片；头像与背景图更换时自动清理旧文件。
- **原生能力扩展**（`MainActivity.kt` / `NativeBridge`）：新增 `pickImage`（`ACTION_OPEN_DOCUMENT` + 最长边降采样 JPEG 入私有目录）、`deleteFile`（仅限 `user_media`）、`cacheSize`、`clearCache`（仅清理 `cacheDir` / `externalCacheDir`）。
- 质量：`flutter analyze` 0 issue；`flutter test` 18 项通过（新增 formatters / settings 4 项）；`flutter build apk --debug` 成功并真机验证亮 / 暗主题、纯色 / 渐变 / 图片背景、旋转 / 模糊 / 遮罩、头像选择、缓存清除、悬浮 / 经典导航切换。

## 2026-12-21 · 安卓端真机验证与体验改版

- **真机联调**：Redmi（型号 24117RK2CC，Android 17 / SDK 37）USB 调试安装 Debug APK，经 `adb reverse tcp:8080 tcp:8080` 与 `--dart-define=WALLORA_API_BASE=http://127.0.0.1:8080` 连通本机后端；首页、分类、详情、全屏查看链路实测正常。
- **分类页改版**（`categories_page.dart`）：由纵向整宽大类卡片改为顶部搜索入口 + 双列彩色大类卡片（渐变底色、水印图标、图片数 / 子分类数）+ 「风格随选」双列细分类卡片；大类与 41 个细分类各配图标与配色。
- **全屏查看器**（`image_viewer_page.dart`）：详情页点击图片或右下角「全屏」进入沉浸式黑底查看（`immersiveSticky`、Hero 转场、`InteractiveViewer` 1–5 倍缩放、点按显隐顶栏与提示）。
- **应用图标**：新增蓝紫渐变 + 叠放相框山景的 Android 自适应图标（`mipmap-anydpi-v26/ic_launcher.xml`、渐变背景 drawable、各密度前景与传统 `ic_launcher.png`）。
- **环境整理**：Android SDK（`D:\devtools\android_sdk`）与 Pub 缓存（`D:\devtools\pub_cache`）迁至 D 盘并在 C 盘原路径保留目录链接；C 盘可用空间 12.6GB → 18.5GB；`gradle.properties` 增加 `kotlin.incremental=false` 规避本机文件锁导致的 Kotlin 缓存关闭失败。
- 质量：`flutter analyze` 0 issue；`flutter test` 14 项通过；`flutter build apk --debug` 成功并安装到真机。

## 2026-12-20 · 安卓端 Android MVP 第一版

- 新增 Flutter 安卓工程 `apps/mobile`（Flutter 3.50.3 / Dart 3.14.3，compileSdk 36 / minSdk 24，包名 `com.cycads.app.wallora`）：首页双列瀑布流 + 类目筛选 + 精选条、分类页、搜索（历史 + 热门标签）、详情页（大图缩放 / 收藏 / 保存相册 / 设为壁纸）、收藏页、登录注册、游客态（设备指纹）。
- 原生能力：`MethodChannel("wallora/native")` 的 `saveToGallery`（Android 10+ MediaStore）与 `setWallpaper`（`WallpaperManager`，桌面 / 锁屏 / 两者）。
- 网络层：统一响应解析与错误提示映射、401 自动用 refresh token 重试一次、token 存系统安全存储；服务端地址由 `--dart-define=WALLORA_API_BASE` 注入。
- 质量：`flutter analyze` 0 issue；`flutter test` 14 项通过；`flutter build apk --debug` 成功（Debug APK 161MB，含全部 ABI 与调试符号）。
- 本机环境：Flutter 3.50.3 安装到 `D:/devtools/flutter_sdk/flutter`；补齐 Android SDK Platform 35/36、Build-Tools 36.0.0、NDK 28.2.13676358、CMake 3.22.1。

## 2026-12-18 · 文档整理与本地环境

- 文档重组：`docs/` 按 `product/`、`architecture/`、`api/` 分层；删除过程性计划 / 规格文档；新增《架构总览》《核心流程图》（Mermaid）；方案文档与变更记录分离。
- 开发数据库由 Docker PostgreSQL（5433）迁移到本机 PostgreSQL（5432），33 张表行数逐一校验一致；Redis 改为本机常驻（应用暂未使用）。

## 2026-12-17 · 内容运营与幻映秀场（v1.4.34 – v1.4.46）

- **图片删除与用户新增**（V12）：删除图片时对象文件在事务提交后清理；管理端支持新增用户（邮箱 / 手机号、角色、Argon2id 密码）。
- **分类与标签扩充**（V13）：9 个一级类目 + 41 个二级分类；102 个受控标签（风格 25 / 主体 41 / 颜色 16 / 地点 20）。
- **命名主题关联分类 / 标签**（V14）：主题可绑定一级类目、二级分类与标签；匹配顺序「直属分类 → 父类目 → 标签加权 → 别名 → 默认主题」，返回命中方式。
- **数据库表名按模块统一前缀**（V15）：`sys_` / `cms_` / `stat_` / `quota_` / `ingest_` / `storage_settings`，共 33 张表，保留数据、索引、外键与序列。
- **管理端**：角色 / 存储页布局优化、提示文案加背景、图片管理删除、新增用户、命名词库主题绑定分类标签。
- **用户端幻映秀场**：新增「胶片叠影」（10 张左右交叉叠放）与「帧闪剧照」（17 张串行加载、由小到大放大入场带光晕、扇形 / 错落阶梯），共 17 幕。
- 质量：`mvn test` 315 项通过（含 ArchUnit）；两端 `build` 通过；管理端与用户端 Playwright UI 冒烟通过（用户端 76 项，控制台零错误）。

## 2026-12-14 – 2026-12-16 · 首版主体落地（v1.0 – v1.4.33）

- **后端**：多模块工程（7 个业务模块 + `apps/server`）；账号 / JWT / RBAC（14 个权限点）；内容库（分类树、标签、图片、合集、收藏、审核日志）；标题命名词库与提供方 SPI；首页主视觉配置；本地磁盘与 S3 兼容存储（R2 / OSS / COS / MinIO）在线切换与同步；声明式图源（API / 站点 / 本地目录）+ 定时增量采集 + 入库校验组件链；配额 / 订单 / 会员表预留。
- **管理端**（React 19 + Vite 8 + antd 6）：工作台、图片库、分类管理、标签管理、命名词库、首页主视觉、图源管理、采集任务、校验组件、用户管理、角色管理、存储管理。
- **用户端**（React 19 + Vite 8 + GSAP 3）：首页极光瀑布、探索筛选、详情灯箱、收藏、登录注册、幻映秀场（初版 15 幕，后扩至 17 幕）。
- **数据库**：Flyway V1–V15 全部应用；实体字段补齐 Javadoc；`ddl-auto=validate` 校验通过。

## 2026-12-14 · 方案基线（v1.0 – v1.4.0）

- v1.0 初版方案（竞品对比、商业判断、架构、功能清单、数据模型、技术选型）。
- v1.1 技术选型改为 Spring Boot 主方案 + 独立图像 worker；补充内容授权细则。
- v1.2 个人开发实施计划、Windows 工具链、单机部署、网络与合规要求、海外扩展策略。
- v1.3 统一首版不做会员 / 支付 / 广告；明确游客与注册用户下载配额。
- v1.4 技术基线定为 Spring Boot 4.x + JDK 17；保留 PC 用户端与管理端；补充商店资质与内容安全风险判定。
