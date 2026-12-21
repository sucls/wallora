# 移动端（安卓）真机联调与端口接入指南

> 适用：`apps/mobile`（Flutter 安卓端）与本地后端 `apps/server` 联调，以及同一台 Windows 开发机上通过 80 端口访问 Wallora。
> 结论：**日常使用只需 `http://192.168.0.100/wallora`**，不用 USB、不用 `adb reverse`、不用在防火墙放行 17080。

## 1. 端口规划（Wallora 专用段 17000–17099）

| 服务 / 入口 | 端口 | 说明 |
|---|---|---|
| **nginx 统一入口** | **80** | 按项目前缀映射：`/wallora/` → 本机 `17080`；静态根目录 `D:\devtools\nginx-1.13.6\html` |
| 后端 Spring Boot | **17080** | 原 `8080`；只监听本机，局域网经 nginx 80 / 备用网关 17088 访问 |
| 局域网备用网关 | **17088** | 普通用户态 nginx 实例（无需管理员），与 80 端口规则一致 |
| 管理端 Vite dev / preview | **17000** | 原 `8000`；`/api`、`/files` 代理到 `localhost:17080` |
| 用户端 Vite dev / preview | **17001** | 原 `5173`；代理同上 |
| Android 更新包静态目录 | 80 / 17088 | `html/wallora-update/`（清单 `latest.json` + APK），不占后端端口 |

**为什么选 17xxx**：IANA 端口分三类——系统端口 `0–1023`、注册/用户端口 `1024–49151`、动态/临时端口 `49152–65535`。`17000–17099` 落在注册端口段，不与应用惯用端口（`8080`、`8000`、`5173`、`3000`）冲突，也不会被 Windows 动态端口分配抢占。约定是「一个项目占一段」：本机统一走 80 并挂项目前缀，后端用 `17xxx` 收口，方便同机共存的其它项目继续用各自前缀（如 `/other/`）。

## 2. 80 端口按项目前缀映射原理

```mermaid
flowchart LR
    subgraph Phone["手机 / 浏览器"]
      APP["App 基址<br/>http://192.168.0.100/wallora"]
      WEB["浏览器<br/>http://192.168.0.100/wallora/"]
    end
    APP -->|"/wallora/api/v1/**<br/>/wallora/files/**"| N80["本机 nginx :80"]
    WEB --> N80
    N80 -->|"去掉 /wallora 前缀<br/>proxy_pass 17080/"| BE["Spring Boot :17080<br/>/api/v1/** /files/**"]
    N80 -->|"/wallora-update/**"| STATIC["D:/devtools/nginx-1.13.6/html/<br/>wallora-update/"]
    BE --> PG[("PostgreSQL :5432")]
    BE --> OBJ["本地 data/ 或 S3"]
```

对应 `D:\devtools\nginx-1.13.6\conf\nginx.conf` 的 80 server 规则（已写入配置，**需管理员重启一次 nginx 服务生效**）：

```nginx
server {
    listen 80;
    server_name localhost;

    location / { root html; index index.html; }          # 其它项目/静态页仍走根路径

    location = /wallora { return 301 /wallora/; }
    location = /wallora/ {                               # 浏览器打开可看到服务自述 JSON
        default_type application/json;
        return 200 '{"code":0,"message":"ok","data":{"service":"wallora","api_base":"/wallora","api":"/wallora/api/v1/","update":"/wallora-update/latest.json"}}';
    }
    location /wallora/wallora-update/ { alias D:/devtools/nginx-1.13.6/html/wallora-update/; }
    location /wallora-update/         { alias D:/devtools/nginx-1.13.6/html/wallora-update/; }
    location /wallora/ {
        proxy_pass http://127.0.0.1:17080/;              # 关键：末尾 / 会去掉 /wallora 前缀
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 300s;
        proxy_send_timeout 300s;
        client_max_body_size 64m;
    }
}
```

> 注意：`proxy_pass http://127.0.0.1:17080/;` 末尾的 `/` 不能丢，否则上游会收到 `/wallora/api/...` 路径导致 404。后端 `/files/**` 下载签名逻辑依赖请求 URI 中的 `/files/` 段，因此必须去前缀转发。

### 2.1 让配置生效（需管理员一次）

nginx 服务以 nssm 服务方式运行在系统会话，普通终端执行 `nginx -s reload` 会报 `Access is denied`。任选其一：

```powershell
# 管理员终端（右键开始菜单 → 终端(管理员) / Windows PowerShell(管理员)）
Restart-Service nginx
# 或：cd D:\devtools\nginx-1.13.6; .\nginx.exe -t -c conf/nginx.conf; .\nginx.exe -s reload -c conf/nginx.conf
```

重启后验证：

```bash
curl -s http://192.168.0.100/wallora/
curl -s -o /dev/null -w "%{http_code}\n" http://192.168.0.100/wallora/api/v1/home-hero   # 200
curl -s -o /dev/null -w "%{http_code}\n" http://192.168.0.100/wallora-update/latest.json  # 200
```

### 2.2 管理员操作前 / 无管理员权限时：17088 备用网关

系统防火墙已按程序放行 `D:\devtools\nginx-1.13.6\nginx.exe`（Private + Public、任意端口），因此可用同一 exe + 独立配置 `conf/wallora-lan.conf` 监听 `17088`，规则与 80 端口一致，无需管理员：

```bat
rem 启动（后台）；停止传 stop；查看状态传 status
tools\wallora-lan-gateway.cmd
```

- 手机「服务端地址」填 `http://192.168.0.100:17088/wallora`（规则相同，仅多端口）；更新清单仍取 80 端口。
- 该实例不随开机自启；需要长期使用可把脚本快捷方式放进 `shell:startup`，但推荐用管理员方案把 80 端口规则落地后停掉它。

## 3. App 端服务端地址

| 场景 | 服务端地址 | 依赖 |
|---|---|---|
| 同局域网真机（推荐） | `http://192.168.0.100/wallora` | 电脑 nginx 80 规则已生效；无 USB |
| 备用网关（无管理员） | `http://192.168.0.100:17088/wallora` | `wallora-lan-gateway.cmd` 运行中 |
| USB 真机调试 | `http://127.0.0.1:17080` | `adb reverse tcp:17080 tcp:17080` |
| Android 模拟器 | `http://10.0.2.2:17080`（默认值） | 宿主机后端 17080 |
| Vite 前端开发 | `http://localhost:17001` / `http://localhost:17000` | 代理到 `17080` |

- 编译期默认值来自 `--dart-define=WALLORA_API_BASE=...`（`lib/core/config/app_config.dart`）；运行期可在 **我的 → 设置 → 服务端与更新 → 服务端地址** 修改并持久化，换 IP/换入口无需重装。
- App 的 URL 拼接是「基址（去末尾斜杠） + 请求路径」：基址 `http://192.168.0.100/wallora` + `/api/v1/home-hero` → `http://192.168.0.100/wallora/api/v1/home-hero`；后端返回的相对图片地址 `/files/...` 也落在 `/wallora/files/...`。
- **检查更新**仍取同主机标准端口的根路径 `http://192.168.0.100/wallora-update/latest.json`（`update_config.dart` 由基址取 scheme+host，丢弃端口与路径），因此换了基址前缀也不受影响。
- 修改地址并保存后，若首页仍是旧错误态，点重试、下拉刷新或重启 App。

## 4. USB 调试方式（仅安装 APK / 无 Wi-Fi 时兜底）

前置：后端已启动（`http://127.0.0.1:17080` 可访问）、手机已开开发者选项与 USB 调试、`adb` 可用。

```bash
adb devices
adb reverse tcp:17080 tcp:17080
adb reverse --list                         # 应出现 tcp:17080 tcp:17080
flutter run --dart-define=WALLORA_API_BASE=http://127.0.0.1:17080

# 构建并安装
flutter build apk --debug --dart-define=WALLORA_API_BASE=http://127.0.0.1:17080
adb install -r build/app/outputs/flutter-apk/app-debug.apk
```

USB 断开 / 重新插拔后 `adb reverse` 映射会消失；日常使用请直接用 `http://192.168.0.100/wallora`，不依赖 USB。

## 5. 应用内检查更新与发布新版本

```mermaid
flowchart LR
    A["设置页点「检查」"] --> B["GET http://主机:80/wallora-update/latest.json"]
    B -->|versionCode 更大| C["弹窗：版本 / 大小 / SHA-256 / 更新说明"]
    C --> D["原生 DownloadManager 下载 APK"]
    D --> E["FileProvider 调起系统安装器"]
    E --> F["用户点安装 → 覆盖升级，保留数据"]
```

### 5.1 清单与静态目录

- 清单：`http://<主机>/wallora-update/latest.json`；安装包：`http://<主机>/wallora-update/wallora-android.apk`（同时镜像在 `/wallora/wallora-update/`）。
- 根路径 `/wallora-update/` 必须保留：已安装 App 的更新推导固定取根路径，删除会导致旧包无法检查更新。
- 静态根目录 `D:\devtools\nginx-1.13.6\html\wallora-update\` 由 nginx 直接提供，无需重启后端。

### 5.2 发布步骤

```bash
# 1. 提升版本号：apps/mobile/pubspec.yaml 的 version: x.y.z+n（n 为 versionCode，必须递增）
#    同步更新 lib/core/config/app_config.dart 的 appVersion

# 2. 构建（定义为局域网入口基址，装好后仍可在设置里改）
cd apps/mobile
flutter build apk --debug --dart-define=WALLORA_API_BASE=http://192.168.0.100/wallora

# 3. 发布：复制 APK 并生成 latest.json（size/sha256/versionCode/notes）
cd ../..
node tools/publish-mobile-update.mjs \
  --out "D:/devtools/nginx-1.13.6/html/wallora-update" \
  --notes "本次更新说明"

# 4. 校验
curl http://127.0.0.1/wallora-update/latest.json
```

`latest.json` 示例：

```json
{
  "platform": "android",
  "versionName": "0.1.3",
  "versionCode": 4,
  "apkUrl": "/wallora-update/wallora-android.apk",
  "size": 168465135,
  "sha256": "ed2c634b...",
  "notes": "更新说明",
  "publishedAt": "2026-12-21T04:06:17.341Z"
}
```

### 5.3 手机端操作

1. 「我的 → 右上角设置 → 检查」，有新版本后点「下载并安装」。
2. 首次会跳到系统「安装未知应用」授权页：打开开关并确认，返回后再点一次「下载并安装」。
3. 下载完成后通过 `FileProvider` 调起 MIUI 系统安装器，用户确认安装；系统不允许静默覆盖安装。
4. 覆盖升级必须保持**同一签名密钥**（当前为 Debug 签名；正式发版前固定 release keystore 并提升版本号）。
5. 升级保留服务端地址、主题、头像、背景图与登录令牌；只有 `pm clear` 会清空。

## 6. 联调请求与鉴权链路

1. 首次启动 App 生成设备指纹，调 `POST /api/v1/auth/guest` 换游客令牌；
2. `accessToken / refreshToken` 存系统安全存储（`flutter_secure_storage`），不落普通偏好；
3. 后续请求自动附 `Authorization: Bearer ...`；
4. access 过期返回 401 时用 refresh token 静默续期并重试一次；仍失败则清理令牌重走游客 / 登录；
5. 后端异常统一映射为中文 `ApiException`，展示为页面错误态或 Snackbar。

原生能力（保存相册、设壁纸、相册选图、缓存统计 / 清理、版本读取、下载并调起安装）走 `MethodChannel("wallora/native")`，与后端无关但同样在真机验证。

## 7. 真机验证与自动化检查

```bash
adb exec-out screencap -p > .smoke/shot.png          # 截图
adb shell uiautomator dump /sdcard/ui.xml            # 取语义控件坐标
adb exec-out cat /sdcard/ui.xml > .smoke/ui.xml
adb shell input tap 424 2260                         # 点击（像素坐标）
adb shell input swipe 640 1700 640 800 300           # 滑动
adb logcat -d --pid=$(adb shell pidof com.cycads.app.wallora) -t 80
adb shell svc power stayon true / false              # 测试期间保持亮屏，结束后恢复
adb shell wm dismiss-keyguard                        # 非安全锁屏时解锁
adb shell pm clear com.cycads.app.wallora            # 清空应用数据，回到首次启动
```

- `uiautomator dump` 的 `bounds` 即 `input tap` 坐标参考；避开悬浮导航胶囊边缘与系统手势区。
- 同一时间只保留一台在线设备，或 `adb -s <序列号>` 指定设备。
- Flutter 侧：`flutter analyze` 与 `flutter test`（含 URL 前缀拼接、更新清单推导、设置持久化等用例）。

## 8. 常见问题排查

| 现象 | 排查与处理 |
|---|---|
| `No Android SDK found` | 设置 `ANDROID_HOME` / `ANDROID_SDK_ROOT` 指向 `D:\devtools\android_sdk`；Gradle 缓存用 `GRADLE_USER_HOME=D:\mavenRepository` |
| `INSTALL_FAILED_USER_RESTRICTED` | 开发者选项打开「USB 安装」后重新 `adb install -r` |
| 打开 `http://192.168.0.100/wallora/` 返回 404 | 80 端口 nginx 服务尚未重载新配置：管理员执行 `Restart-Service nginx`（见 2.1）；或先用 17088 备用网关（见 2.2） |
| 访问 `/wallora/api/...` 返回 502 | 后端未启动或不在 17080：确认 `curl http://127.0.0.1:17080/api/v1/home-hero` 为 200，必要时重启 `java -jar apps/server/target/wallora-server.jar` |
| 访问 `/wallora/api/...` 返回后端 404 | nginx 的 `proxy_pass` 末尾漏了 `/`（会带上 `/wallora` 前缀），检查配置后重载 |
| 拔掉 USB 后提示网络有问题 | App 里保存的还是 `http://127.0.0.1:17080`（依赖 `adb reverse`）。到设置改成 `http://192.168.0.100/wallora` 保存后重试 / 重启 App |
| 手机打不开 80 或 17088 | 确认手机与电脑同一 Wi-Fi；电脑浏览器本机可访问局域网 IP；`netstat -ano | findstr :80`、`:17088` 有监听 |
| 后端 17080 被占用 | `netstat -ano | findstr :17080` 找进程；或临时 `WALLORA_PORT=17081` 启动并同步改 nginx / Vite 代理 |
| 端口 `17000`/`17001` 被占 | Vite 会自动递增端口，请以终端输出地址为准；同时同步 `.env` / `application.yml` 的 `WALLORA_CORS_ORIGINS` |
| 浏览器调接口被 CORS 403 | 前端必须用 `http://localhost:17001` / `http://localhost:17000` 访问（与白名单一致），不要用 `127.0.0.1` |
| 显示但图片裂开 | 确认 `/wallora/files/...` 可经网关返回 200；检查后端存储根与签名参数是否过期 |
| 检查更新失败 / 404 | `curl http://电脑IP/wallora-update/latest.json` 是否 200，`html/wallora-update/` 是否有 `latest.json` 与 APK |
| 检查更新提示已是最新 | 发布前递增 `pubspec.yaml` 的 `+n` 并重新构建、执行发布脚本 |
| 下载完未自动弹安装器 | 确认已允许「安装未知应用」；也可从通知栏下载完成通知点开安装 |
| MIUI 安装后锁屏 / 息屏 | 测试期间 `svc power stayon true`，结束后改回 `false` |
| Gradle 报 Kotlin 增量缓存 / 文件锁 | 保持 `apps/mobile/android/gradle.properties` 中 `kotlin.incremental=false` |
| 安装器提示签名不一致 | 新包必须与原包同一签名；确认下载完整（核对清单 size / sha256） |

## 9. 安全边界

- 明文 HTTP 与 `adb reverse` 仅限本地开发调试；发布版本改用 HTTPS 域名并关闭 `usesCleartextTraffic`。
- 服务端密钥、数据库口令只放 `.env` / 环境变量，仓库仅保留 `.env.example` 占位值。
- 令牌只存系统安全存储，不进入 URL；日志与文档不记录令牌、密码与真实密钥。
- 后端 17080 不对外暴露：局域网只开放 nginx 80（及备用 17088），不在 Windows 防火墙为 17080 添加入站规则。
- `clearCache` 只清理 `cacheDir` / `externalCacheDir`，不删登录态、头像、背景图与相册文件；`deleteFile` 仅允许删除 `files/user_media` 下文件。
- 应用内更新只下载同源静态清单指向的 APK，系统安装器始终要用户确认；正式发版固定 release 签名并校验 SHA-256。

## 10. 相关文件

| 文件 | 说明 |
|---|---|
| `apps/mobile/lib/core/config/app_config.dart` | 编译期 `WALLORA_API_BASE`（默认模拟器 `http://10.0.2.2:17080`）与版本号 |
| `apps/mobile/lib/core/config/update_config.dart` | 由服务端基址推导更新清单地址（同主机 80/443，丢弃基址端口与路径） |
| `apps/mobile/lib/core/models/app_update_info.dart` | 更新清单模型与版本比较 |
| `apps/mobile/lib/core/settings/app_settings.dart` | 运行时服务端地址（含路径前缀）、主题、背景、头像、悬浮导航持久化 |
| `apps/mobile/lib/core/network/api_client.dart` | 统一请求、鉴权头、401 刷新重试、错误映射 |
| `apps/mobile/lib/core/session.dart` | 游客登记、登录注册、令牌恢复与收藏同步 |
| `apps/mobile/android/app/src/main/AndroidManifest.xml` | 网络权限、开发明文 HTTP、安装未知应用权限与 FileProvider |
| `apps/mobile/android/app/src/main/kotlin/com/cycads/app/wallora/MainActivity.kt` | `MethodChannel("wallora/native")` 原生能力（含 `getAppInfo`、`downloadAndInstall`） |
| `D:\devtools\nginx-1.13.6\conf\nginx.conf` | 80 端口入口与 `/wallora/` 项目前缀映射（需管理员重启 nginx 服务生效） |
| `D:\devtools\nginx-1.13.6\conf\wallora-lan.conf` | 17088 备用网关配置 |
| `tools/wallora-lan-gateway.cmd` | 启动 / 停止 / 查看 17088 备用网关 |
| `tools/publish-mobile-update.mjs` | 复制 APK 并生成 `latest.json` 的发布脚本 |
| `apps/server/src/main/resources/application.yml` | 后端端口 `WALLORA_PORT:17080`、CORS 白名单 `17001/17000` |
