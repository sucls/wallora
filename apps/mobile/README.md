# mobile · 安卓端（Flutter）

Wallora 壁纸安卓客户端。首个客户端：壁纸是手机场景，PC 端与后台是配套。

当前为 **Android MVP 第一版**（`0.1.3`），已实现：

- 首页：编辑精选条 + 一级类目筛选 + 双列瀑布流无限滚动（下拉刷新、触底加载）
- 分类页：顶部搜索入口 + 双列彩色大类卡片（9 个类目，渐变底色 / 图标 / 数量）+ 「风格随选」双列细分类卡片（41 个）；点大类进入图片列表后，顶部提供「全部 / 各二级小类（含数量）」横向筛选条可进一步过滤
- 搜索页：关键词搜索（保留最近 10 条）+ 热门标签
- 详情页：大图预览（点击图片或「全屏」进入沉浸式全屏查看：Hero 转场、双指缩放、点按显隐操作栏）、标题 / 作者 / 尺寸 / 分类 / 标签 / 许可提示、收藏、保存到相册、设为壁纸（桌面 / 锁屏 / 两者，原生 `WallpaperManager`）
- 应用图标：蓝紫渐变 + 叠放相框山景的 Android 自适应图标（`mipmap-anydpi-v26/ic_launcher.xml` + 各密度前景/传统图标）
- 收藏页：需登录；收藏变化自动刷新
- 个人中心：可更换本机用户头像（相册选图 / 移除）、设置入口、下载额度说明与关于信息
- 设置页：主题模式（跟随系统 / 亮色 / 暗色）；背景主题（默认 / 纯色 10 色 / 渐变 9 组 / 自选图片，图片支持旋转 90° 步进、模糊 0–24、遮罩 0–85%）；浅色背景自动匹配浅色界面，图片背景按明暗叠加柔化遮罩；全屏悬浮导航开关；**服务端地址修改（运行时生效、无需重装）与检查更新**；缓存统计（内存 + 临时目录）与清理
- 应用内更新：设置页「检查更新」读取同主机 80/443 端口的 `/wallora-update/latest.json`，比较 `versionCode`；有新版本时展示大小 / SHA-256 / 更新说明，确认后由原生 `DownloadManager` 下载 APK，完成后通过 `FileProvider` 自动调起系统安装器（首次需允许「安装未知应用」，同签名覆盖安装保留数据）
- 全屏悬浮导航：默认内容延伸到屏幕底部，「发现 / 分类 / 收藏 / 我的」以高通透磨砂玻璃胶囊悬浮显示（`BackdropFilter` 高斯模糊 30 + 半透明底 + 顶部高光 + 选中项细描边胶囊），可在设置中切回经典底部导航栏
- 磨砂玻璃详情浮层：瀑布流与编辑精选图片标题条、图片细亮边、详情页「全屏」胶囊按钮均采用 `GlassOverlay` / `BackdropFilter` 毛玻璃效果
- 登录 / 注册：邮箱或手机号 + 密码（≥8 位），JWT 自动续期（access 过期用 refresh 静默重试一次）
- 游客态：首次启动用设备指纹登记游客身份（`POST /api/v1/auth/guest`），可匿名浏览与下载
- 服务端地址：`--dart-define=WALLORA_API_BASE=...` 注入默认值（模拟器 `http://10.0.2.2:17080`）；支持在「设置 → 服务端与更新」运行时修改并持久化，真机局域网填 `http://192.168.0.100/wallora`（nginx 80 端口按项目前缀映射），USB 调试用 `http://127.0.0.1:17080`（详见 [真机联调指南](../../docs/development/mobile-debugging.md)）

## 目录结构

```
lib/
├─ main.dart
├─ app/                     # 入口、明暗主题与调色板、全局背景层、悬浮底部导航壳
├─ core/
│  ├─ config/               # 编译期配置（默认服务端地址、版本）与更新清单地址推导
│  ├─ models/               # 模型（与 contracts/openapi.yaml 对齐）+ 更新清单模型，含响应解析与工具
│  ├─ network/              # ApiClient（统一响应/错误映射/401 刷新重试）、WalloraApi（业务接口）
│  ├─ platform/             # NativeBridge：相册保存 / 设壁纸 / 相册选图 / 缓存统计与清理 / 版本读取 / 下载并调起 APK 安装
│  ├─ session.dart          # 登录态 + 收藏集合（ChangeNotifier + InheritedNotifier）
│  ├─ settings/             # AppSettings：主题模式、背景主题、头像、悬浮导航、服务端地址（持久化 + SettingsScope）
│  └─ storage/              # TokenStorage（安全存储 / 内存实现，便于测试）
├─ features/
│  ├─ home/                 # 首页
│  ├─ browse/               # 通用筛选图片列表页（分类 / 小类 / 标签 / 关键词）
│  ├─ categories/           # 分类页
│  ├─ search/               # 搜索页
│  ├─ detail/               # 详情页（保存 / 设壁纸 / 收藏）与全屏查看器 image_viewer_page.dart
│  ├─ favorites/            # 收藏页
│  ├─ settings/             # 设置页（主题 / 背景 / 悬浮导航 / 服务端地址与检查更新 / 缓存）
│  └─ account/              # 个人中心（头像编辑）+ 登录注册页
└─ shared/
   ├─ widgets.dart          # 远程图片、用户头像、瀑布流、错误/空态
   └─ formatters.dart       # 字节数格式化
```

## 本地运行

前置：服务端已启动（默认 `17080`）；Android 模拟器或真机已连接。

```bash
# 1. 拉依赖
flutter pub get

# 2. 模拟器：10.0.2.2 指向宿主机 17080，默认即可
flutter run

# 真机（同局域网，推荐）：nginx 80 端口按项目前缀 /wallora/ 反代后端，无需 USB
flutter run --dart-define=WALLORA_API_BASE=http://192.168.0.100/wallora
# 或 USB 调试：adb reverse 把手机 127.0.0.1:17080 映射到电脑后端
adb devices
adb reverse tcp:17080 tcp:17080
flutter run --dart-define=WALLORA_API_BASE=http://127.0.0.1:17080

# 3. 验证
flutter analyze
flutter test
flutter build apk --debug --dart-define=WALLORA_API_BASE=http://192.168.0.100/wallora
adb install -r build/app/outputs/flutter-apk/app-debug.apk

# 4. 生成 APK 并提交到后台「应用发布」（无需手改 pubspec.yaml）
#    一条命令完成版本自动递增 + 写回 pubspec + 构建 + 上传（默认 http://127.0.0.1:17080）
#    只升 versionCode 用 --bump build；显式指定版本用 --version x.y.z+code；--dry-run 预览
node ../../tools/publish-mobile-update.mjs --build --notes "本次更新说明"
#    已有 APK 可省略 --build（不自动递增）；需要管理端令牌/账号时可用 --email/--password 或 .env 中的 WALLORA_ADMIN_TOKEN
#    发布后手机端在 设置 → 服务端地址 填当前后端基址、点「检查更新」即可升级
```

真机联调的原理、安装启动、截图 / 控件定位 / 重启后恢复映射、局域网访问与防火墙排查、应用内检查更新与发布流程见：
[`docs/development/mobile-debugging.md`](../../docs/development/mobile-debugging.md)。

本机 Flutter 环境说明（本次搭建时安装）：

- SDK：`D:\devtools\flutter_sdk\flutter`（Flutter 3.50.3 / Dart 3.14.3），使用国内镜像 `PUB_HOSTED_URL=https://pub.flutter-io.cn`、`FLUTTER_STORAGE_BASE_URL=https://storage.flutter-io.cn`；Pub 缓存已迁至 `D:\devtools\pub_cache`
- Android SDK：`D:\devtools\android_sdk`（NDK 28.2 / Platform 35、36 / Build-Tools 36.0.0 / CMake 3.22.1；C 盘原路径保留目录链接）
- Android 配置：Gradle 9.5、AGP 9.3.1、Kotlin 2.4.20、compileSdk 36、minSdk 24；`android/gradle.properties` 关闭了 Kotlin 增量编译（`kotlin.incremental=false`），避免本机文件锁导致的 caches-jvm 关闭报错
- 用户环境变量（已持久化，新开终端直接可用 `flutter` / `dart` / `adb`）：用户 `Path` 追加 `D://devtools//flutter_sdk//flutter//bin` 与 `D://devtools//android_sdk//platform-tools`；`ANDROID_HOME=D://devtools//android_sdk`、`PUB_CACHE=D://devtools//pub_cache`、`PUB_HOSTED_URL=https://pub.flutter-io.cn`、`FLUTTER_STORAGE_BASE_URL=https://storage.flutter-io.cn`

## 实现约束

1. **模型的单一来源是 `contracts/openapi.yaml`**：目前模型按契约手写在 `lib/core/models/models.dart`，改动 API 时需同步；后续接入 `openapi-generator` 只生成 Dart model，API client 仍手写薄封装（统一鉴权、重试、超时、错误码映射）。
2. **「设为壁纸」走原生代码**：`MainActivity.kt` 中 `MethodChannel("wallora/native")` 调 `WallpaperManager`；Android 7+ 桌面 / 锁屏 flag 行为因 ROM 而异，部分国产 ROM 不支持单独设锁屏。保存到相册在 Android 10+ 走 MediaStore（无需权限），Android 9 及以下需 `WRITE_EXTERNAL_STORAGE`。
3. **本地开发明文 HTTP**：`AndroidManifest.xml` 为联调开启了 `usesCleartextTraffic="true"`，正式发版应改 HTTPS 并关闭。
4. **Token 安全**：access / refresh token 存系统安全存储（`flutter_secure_storage`），不落普通偏好；设备指纹放偏好存储。
5. **特效策略**：不逐一对齐 Web 端幻映秀场，只保留瀑布流与淡入过渡（移动端优先流畅与电量）。
6. **主题与背景**：页面颜色统一取自 `WalloraPalette`（`ThemeExtension`），禁止硬编码；自定义背景开启时 `scaffoldBackgroundColor` 透明，由 `AppBackground` 绘制纯色 / 渐变 / 图片层，卡片与输入框使用半透明玻璃色。纯色 / 渐变背景按自身明暗自动匹配浅 / 深界面；图片背景沿用主题明暗并叠加同色系柔化遮罩（遮罩浓度可调）。
7. **本地图片**：头像与背景图由原生 `pickImage` 按最长边降采样压缩为 JPEG 存入 `files/user_media`（不落缓存，清缓存不误删）；删除仅允许该目录内文件。
8. **更新分发与安装**：更新清单与 APK 跟随设置页配置的服务端基址（保留端口与 `/wallora` 前缀），由后端「应用发布」动态提供（例如基址 `http://192.168.0.100/wallora` → `/wallora/wallora-update/latest.json`，基址 `http://127.0.0.1:17080` → `/wallora-update/latest.json`）；nginx 只保留 `/wallora/` 一条代理，去前缀后命中后端 `/wallora-update/*`，不托管静态目录、也不再单配 `/wallora-update/` 代理。版本号以 `pubspec.yaml` 的 `version: x.y.z+n` 为准（`n` 为 `versionCode`）。安装走 `DownloadManager` + `FileProvider` + `REQUEST_INSTALL_PACKAGES`，覆盖升级必须保持同一签名密钥；系统安装器始终需要用户确认。
9. **局域网路径映射**：业务 API 通过 `http://192.168.0.100/wallora` 访问（nginx 80 端口去掉 `/wallora` 前缀转发到后端 17080，`/wallora/api/**` → `/api/**`、`/wallora/files/**` → `/files/**`），App 的 URL 拼接为「基址 + 请求路径」，支持基址携带路径前缀；无管理员权限时可用 17088 备用网关，同样以 `/wallora` 为基址。

## 尚未完成（后续迭代）

- 服务端下载配额扣减与 `stat_download_logs`（当前保存到相册不计次，仅在个人中心说明规则）
- 1080p 派生图：首版直接下载原图，待 worker 派生管线接入后切换
- 首页 / 详情骨架屏、网络图片持久化磁盘缓存、离线状态提示
- 审核与举报入口、隐私政策页面（上架前必备）
- 接入 `openapi-generator` 自动生成 Dart model，替换手写模型
