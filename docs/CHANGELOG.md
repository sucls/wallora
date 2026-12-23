# 变更记录（CHANGELOG）

> 只保留里程碑与对使用 / 架构有影响的变更；逐次微调的完整过程见 git 提交记录。

## 2026-12-23 · 发布脚本自动递增版本号（免手改 pubspec.yaml）

- `tools/publish-mobile-update.mjs` 的 `--build` 现在会先查询后台当前同渠道最大 `versionCode`，自动将 `apps/mobile/pubspec.yaml` 的 `version` 补丁号与 `versionCode` 各 +1 并写回（如 `0.1.10+11` → `0.1.11+12`），再构建与上传，保证 APK 内部版本与后台一致；发布只需 `node tools/publish-mobile-update.mjs --build --notes "本次更新说明"`。
- 新增 `--bump patch|build|none`、`--version x.y.z+code`、`--dry-run`（预览版本计划，不写文件/不构建/不上传）；省略 `--build` 时不自动递增并校验版本高于后台最大版本。
- `.env` / `.env.example` 补 `WALLORA_FLUTTER`、`WALLORA_API_BASE`（`--build` 注入 `--dart-define`，保证全新安装默认地址正确）；同步更新 `docs/development/mobile-debugging.md`、`apps/mobile/README.md`、`docs/architecture/ADR-010-app-release-backend.md`；`node --check` 与 `--dry-run` 各模式验证通过。

## 2026-12-23 · 安卓 0.1.10 (11)：翻看卡片自然倾斜 + 后台更新流程端到端验证

- **卡片倾斜**：`swipe_page.dart` 按图片 ID 生成稳定的基础倾角（约 ±2.2°～4°），前景卡静止时即带自然倾斜，拖拽时叠加顺/逆时针偏转；后排卡在基础倾角上逐层错开（±1.3°/2.5°），切换卡片随 220ms 动画平滑过渡。
- **发布与更新**：`pubspec.yaml` 升至 `0.1.10+11`，经 `tools/publish-mobile-update.mjs` 唯一后台入口发布（debug 签名，与真机已装包一致），清单与 APK 由 `/wallora/wallora-update/*` 单条 nginx 反代提供。
- **真机验证**：设置页「检查更新」→ 弹窗（0.1.9(10) → 0.1.10(11)、161 MB、SHA-256、更新说明）→「下载并安装」→ 系统 `DownloadManager` 下载完成自动调起 MIUI 安装器 → 覆盖安装成功；启动后账号/服务端地址/收藏保留，翻看页正卡与后排卡倾斜层次生效，切换卡片倾角随 ID 变化。

## 2026-12-23 · 管理端「应用发布 / 访问凭证」弹窗布局优化

- 上传 APK 弹窗与生成访问凭证弹窗宽度加宽至 820px 并居中；版本名/版本号、渠道/最低兼容版本、备注/有效期等输入项改为两列布局。
- 弹窗主体设置 `maxHeight: calc(100vh - 210px)` + 内部纵向滚动，底部按钮固定；解决内容超出视口时滚动条出现在弹窗外层（`.ant-modal-wrap`/全局）的问题。
- headless 验证 1366×600 下：两个弹窗宽度约 820px、弹窗主体内部滚动（releases 546/390、tokens 802/390）、外层 wrap 与页面均无滚动条。

## 2026-12-23 · 翻看浏览优化：三层卡片层次感 + 全库循环浏览

- **后端队列口径调整**：`SwipeService.feed` 不再硬过滤已反馈图片，改为按 ID 降序逐页遍历全部公开上架图片；每页内按「未反馈优先 → 偏好得分降序 → ID 降序」软排序，游标取本页窗口末 ID，不跳图、不漏图；翻到库底后客户端自动回卷第一页，不再出现「这一批已看完」终态。偏好权重仍只作用于翻看队列。
- **卡片层次感**：`swipe_page.dart` 改为 3 层错落堆叠（顶部露出、逐层缩小/倾斜/压暗），前景卡叠加模糊放大衬底 + 完整 `contain` 主图 + 独立浅色信息栏（标题/尺寸/作者），左右滑印章随拖拽进度渐显。
- **自动续接**：队列低于 4 张时提前拉取下一页并去重追加；游标到底自动回卷第一页循环，仅当图库确实为空时才显示「暂无可翻看的图片」。
- **测试**：`SwipeServiceTest` 更新为「已反馈仍可出现、未反馈优先、游标按窗口末推进不跳图」并新增分页用例；`flutter analyze` 零问题、`flutter test` 29/29 通过。

## 2026-12-23 · 个人访问凭证（Personal Access Token，ADR-011 / V29）

- **数据与安全**：新增 `sys_access_tokens`（V29），凭证格式 `wlr_pat_<43位Base64URL>`，只保存 SHA-256 哈希与展示前缀，明文仅在生成时返回一次；支持备注、有效期（7/30/90/365 天或永不过期，默认 90 天）、scopes 权限范围、吊销与最近使用时间（1 分钟节流更新）。
- **鉴权接入**：`JwtAuthFilter` 识别 `wlr_pat_` 前缀走 `AccessTokenService.authenticate`，其余 Bearer 仍按原 JWT；`AuthPrincipal` 增加 scopes/tokenId，`PermissionInterceptor` 按「角色权限 ∩ 凭证 scopes」校验；`AuthService.me` 返回的权限同步按 scopes 裁剪；普通登录 JWT 与游客流程保持兼容。
- **接口与管理端**：`GET/POST /api/v1/auth/access-tokens`、`GET /api/v1/auth/access-tokens/scopes`、`DELETE /api/v1/auth/access-tokens/{id}`（仅 JWT 登录会话可管理自己的凭证，PAT 不可管理）；管理端新增「系统管理 → 访问凭证」页（GitHub Classic PAT 风格：备注、有效期、按权限分组的 scopes、Chrome 扩展推送 `ingest:run` / APK 发布 `releases:manage` 快捷预设、一次性展示完整凭证、列表状态与吊销）。
- **扩展与脚本**：Chrome 扩展设置改为「访问凭证」并提示用 `wlr_pat_` 凭证（版本 0.5.16，请求协议不变）；`tools/publish-mobile-update.mjs` 的 `--token` / `WALLORA_ADMIN_TOKEN` 可直接传 PAT；`docs/api/auth.md`、`docs/architecture/ADR-011-personal-access-tokens.md`、扩展 README、`.env.example` 同步更新。
- **验证**：新增 `AccessTokenServiceTest`（7 项）、`AccessTokenControllerTest`（6 项）、`PermissionInterceptorTest`（4 项）与 `JwtAuthFilterTest` PAT 用例；`flutter analyze`、移动端更新测试、admin-web 构建、发布脚本语法检查通过。

## 2026-12-23 · nginx 统一为单条 `/wallora/` 代理

- **配置简化**：`deploy/nginx-wallora.conf`、本机 `nginx.conf` 与 `conf/wallora-lan.conf` 去掉 `/wallora-update/` 原样反代与 `/wallora/` 服务自述 JSON，Wallora 只保留 `location = /wallora { return 301 /wallora/; }` 与 `location /wallora/ { proxy_pass http://127.0.0.1:17080/; ... }` 一条代理；API、更新清单、APK 下载与上传全部走这一条。
- **影响**：清单与安装包仍按 App 服务端基址拼接（`/wallora/wallora-update/...`），去前缀后命中后端 `/wallora-update/...`，新包检查更新不受影响；不再单独代理根路径 `/wallora-update/`，硬编码该根路径的旧版 App（0.1.8 及更早）不会收到更新提示。
- **验证**：两份 nginx 配置 `nginx -t` 通过；17088 备用网关已重载，`/wallora/wallora-update/latest.json` 与 APK 均 200，根路径 `/wallora-update/latest.json` 返回 404；80 端口系统服务需管理员执行 `Restart-Service nginx` 后生效。

## 2026-12-23 · Chrome 扩展 0.5.15（支持 SPA 内部滚动容器扫描，修复 pd.qq.com 扫不全）

- **原因**：`pd.qq.com` 等 SPA 页面 `html/body` 不产生窗口滚动条，内容在内部 `overflow-y: auto/scroll` 容器中且常为虚拟列表；旧扫描只用 `document.scrollingElement.scrollHeight` 与 `window.scrollTo`，会立即判定“已到底部”，只收集当前已挂载/已加载的图片，手动滑动后也无法从内部容器继续扫描。
- **修复**：`scanPageImages` 在窗口不可滚动（含 `html/body` overflow hidden）时自动查找内部可滚动容器（支持 `auto/scroll/overlay` 与隐藏滚动条的 `overflow: hidden`），按容器 `scrollTop / clientHeight / scrollHeight` 分段下滚并逐段收集；内部坐标换算为相对容器内容的绝对位置保证排序稳定；`继续` / `从此处扫` 复用容器坐标，重扫后恢复容器原滚动位置。到达底部后连续等待懒加载/无限滚动（连续两次高度不变才判定到底），若高度增长继续向下扫描，仍未结束则标记截断并显示「继续」。
- **测试**：新增 headless 模拟（无窗口滚动条 + 虚拟列表卸载离屏节点 + 延迟加载更多）：重扫收集全部 10 张并恢复容器滚动位置、从此处扫从容器当前位置向下并停在底部、继续扫描按容器坐标接续、底部分批追加内容可继续收集；原有窗口滚动、布局、面板、推送并发、清除结果等全部回归测试通过。

## 2026-12-23 · 发布与更新收口：去掉 nginx 静态 APK 线

- **唯一发布链路**：`tools/publish-mobile-update.mjs` 移除 `--out` / `WALLORA_UPDATE_DIR` 静态目录模式与本地 SHA-256 计算，只保留后台「应用发布」上传；上传文件名带 `版本名+versionCode`（如 `wallora-0.1.9+10.apk`），支持 `WALLORA_FLUTTER` 指定 Flutter 可执行文件。
- **nginx 反代收敛**：`deploy/nginx-wallora.conf` 与本机 `nginx.conf`、`wallora-lan.conf` 移除 `html/wallora-update/` 静态目录托管，统一经 `/wallora/` 去前缀反代（覆盖 API、更新清单/APK 与管理端 APK 上传，`client_max_body_size 600m`）；后续进一步简化为单条 `/wallora/` 规则（见当日「nginx 统一为单条 /wallora/ 代理」）。
- **移动端清理**：移除 `update_config.dart` 遗留的 80 端口 `updateOriginUri` 死代码；`AppUpdateInfo` 注释改为后台发布清单。清单与 APK 地址仍按设置页服务端基址拼接（保留端口与 `/wallora` 前缀）。
- **文档同步**：`docs/product/plan.md`（最终落地口径与宽松校验说明）、`docs/development/mobile-debugging.md`、`docs/architecture/ADR-010-app-release-backend.md`、`apps/mobile/README.md`。
- **已生效**：本机 nginx 80 已加载该阶段配置并删除 `html/wallora-update/` 旧静态目录；`/wallora/wallora-update/latest.json` 返回后台动态清单（0.1.9 / 10），APK 下载 200。

## 2026-12-23 · 移动端检查更新地址跟随服务端基址 + APK 一键构建提交

- **移动端检查更新**：`update_config.dart` 的清单地址改为跟随用户配置的服务端基址（保留端口与 `/wallora` 路径前缀），例如基址 `http://192.168.0.100/wallora` → `.../wallora/wallora-update/latest.json`，基址 `http://127.0.0.1:17080` → `.../wallora-update/latest.json`；APK 地址同样用 `resolveApiUrl(apiBaseUrl, apkUrl)` 拼接，不再假设必须走同主机 80/443 的标准端口，设置页点击「检查更新」后可直接调用后台发布接口获取清单并下载安装。
- **一键提交 APK**：`tools/publish-mobile-update.mjs` 默认走后台「应用发布」接口（默认 `http://127.0.0.1:17080`，可用 `--api`/`WALLORA_UPDATE_API` 覆盖）；新增 `--build`（可选 `--release`）先执行 `flutter build apk` 再上传；未指定 `--apk` 时自动选取最新 APK（`--release` 优先 `app-release.apk`）；自动读取 `pubspec.yaml` 的 `x.y.z+n` 版本；支持 `--token` / `--email --password` 及环境变量 / 项目根 `.env` 中的 `WALLORA_ADMIN_TOKEN`、`WALLORA_ADMIN_EMAIL`、`WALLORA_ADMIN_PASSWORD`。
- **管理端应用发布**：上传 APK 文件名含 `x.y.z+code`（如 `wallora-0.1.9+10.apk`）时自动回填版本名与 versionCode；归档版本合并重复的「发布 / 回滚」为单个按钮（低于当前发布版本时显示「回退分发」并提示仅对未升级用户生效）；上传弹窗提示一键发布命令。
- **验证**：`flutter analyze` 无问题、`flutter test test/update_test.dart` 5 项通过；`tools/publish-mobile-update.mjs` 语法检查与帮助输出正常；admin-web `npm run build` 通过。

## 2026-12-23 · 移动端多样化看图与用户上传共享（v1.4.49 第 2 项，V27 / V28）

- **翻看（探探式左右滑）**：Flyway V27 新增 `cms_swipe_feedbacks` / `cms_swipe_preferences`（登录用户与游客 `deviceFp` 两套部分唯一索引）；`SwipeService` 过滤已反馈图片、按分类与标签累计偏好权重排序，反馈 upsert 幂等，撤回反向扣减偏好且仅撤销本次 like 自动创建的收藏；批量查标签避免 N+1；接入层使用服务层 `ImageSummary`，保持 ArchUnit 分层边界。
- **接口**：`GET /api/v1/swipe/feed`、`POST /api/v1/swipe/feedback`、`DELETE /api/v1/swipe/feedback/{imageId}`；游客与登录用户均可用，偏好只作用于翻看队列，不影响公开列表与搜索排序。
- **UGC 投稿**：Flyway V28 新增 `cms_image_submissions`（`PENDING/APPROVED/REJECTED/REVOKED`）；必须登录、先审后发；JPEG/PNG/WebP/GIF、≤20MB、最长边 ≥600px、每日 5 张、SHA-256 去重、EXIF/GPS 不公开；审核通过后创建公开图片（`source=ugc`、`UGC 用户授权`）并事务提交后调度 `thumb` + `blur` 派生，驳回/撤回删除对象，已通过可下架停用关联图片；错误码 `41002` / `42201`。
- **接口与权限**：C 端 `GET/POST /api/v1/submissions`、`DELETE /api/v1/submissions/{id}`；管理端 `GET /api/admin/submissions?status=`、`POST /{id}/approve|reject|takedown`（`images:write`）。OpenAPI 与 admin-web / portal-web `api-types.ts` 已重生成。
- **三端页面**：移动端底部新增「翻看」页签（卡片堆叠、拖拽手势、喜欢/不喜欢/撤回、详情跳转），「我的」与首页顶栏进入「上传共享 / 我的投稿」（原生选图、授权声明、投稿状态与撤回），`ApiClient` 新增 multipart 上传；管理端新增「内容管理 → 投稿审核」页（状态筛选、预览、修正分类与标题、通过 / 驳回 / 下架）。
- **验证**：`SwipeServiceTest`、`SwipeControllerTest`、`UgcSubmissionServiceTest`、`SubmissionControllerTest`、`ModuleBoundaryTest` 通过；`flutter analyze` 零问题、`flutter test` 29 项通过；admin-web / portal-web 构建与 UI 冒烟通过（管理端 14 项菜单、投稿审核与应用发布，零控制台错误）。
- **移动端发版**：升级 `0.1.9+10`，构建 Debug APK 并经 `tools/publish-mobile-update.mjs --api` 后台发布；顺带修复 `AppReleaseService.upload` 在已有发布版本时 INSERT 早于 `archiveOthers` 触发 `uq_app_releases_published` 唯一索引冲突的问题（现先归档再保存），补回归测试 `uploadArchivesBeforeInsertToAvoidPartialUniqueConflict`。

## 2026-12-23 · PC 用户端沉浸式看图（v1.4.49 第 1 项）

- 在现有灯箱内新增沉浸模式开关（保留普通灯箱）：`F` 键或信息栏「沉浸看图」按钮进入全屏，信息栏隐藏、悬浮工具条自动淡出并在鼠标移动/按键时唤回；偏好记忆到 `localStorage`。首页首屏 CTA 另加「沉浸看图」直达按钮（`openImmersive` 首帧进入沉浸态），无需先点开图片再二次切换。
- 支持 `←` / `→` 切换当前列表相邻图片（上下文由 `LightboxContext` 传入首页首屏 / 瀑布流 / 探索 / 收藏 / 幻映秀场）、`+` / `-` / `0` 与滚轮 / 双击缩放（100%–400%）、缩放后拖拽平移；`Esc` 先退出沉浸，再按一次关闭灯箱。
- 保留收藏、下载原图、复制链接与标签跳转；同步修复 UI 冒烟脚本中已删除的「插画与动漫」分类引用为「二次元」，新增 4 项沉浸式断言，门户 80 项冒烟全通过、无控制台错误。

## 2026-12-23 · 应用发布后台化（ADR-010 / V26，v1.4.49 第 3 项）

- **后端**：新增 `wallora-release` 模块与 `sys_app_releases`（Flyway V26），APK 经 `StorageService` 归档，数据库只存 key / 大小 / SHA-256 / 更新说明 / 状态 / 强制更新与最低兼容 `versionCode`；同渠道仅一条 `PUBLISHED`，`versionCode` 严格递增，历史版本可发布/回滚，超出 `wallora.release.max-history`（默认 20）清理最旧归档包。
- **接口**：管理端 `/api/admin/releases`（GET/POST 上传、publish/rollback/unpublish，权限点 `releases:manage`）；公开兼容路径 `/wallora-update/latest.json`（平铺 JSON，旧版 App 无需改动）与 `/wallora-update/wallora-android.apk` 由后端动态输出，另加 `/api/v1/app/releases/latest` 与不可变历史下载；错误码 46200/46400/46900。
- **管理端**：「系统管理 → 应用发布」页，支持上传 APK、版本策略（强制更新 / 最低版本 / 渠道）、发布 / 下线 / 回滚 / 历史包下载；OpenAPI 与两端 api-types 已重生成。
- **部署**：nginx 移除 `html/wallora-update/` 静态目录 alias，改为原样反代 `/wallora-update/` 与 `/wallora/wallora-update/`，并为 APK 上传放宽 `client_max_body_size 600m`；模板 `deploy/nginx-wallora.conf`，`tools/publish-mobile-update.mjs` 支持 `--api` 后台发布（保留 `--out` 兼容模式）。
- **验证**：`AppReleaseServiceTest` / `AppReleaseControllerTest` / `ModuleBoundaryTest` 与 admin-web 构建通过。

## 2026-12-23 · Chrome 扩展 0.5.14（清理页面标题开头的未读通知计数前缀）

- **原因**：X / Twitter 等站点会把未读通知数拼在标签页标题最前面，例如 `"(1) 雪＊@... (@handle) / X"`；扩展把 `document.title` 作为 `pageTitle` 推送给后端，Push 入库时用 `pageTitle` 作为图片标题，于是管理端部分图片标题开头出现 `(1)`。
- **修复**：`shared.js` 新增 `cleanPageTitle`（去除开头半角/全角括号或方括号中的数字，如 `(1) `、`（3）`、`[12] `）；扫描（`scanPageImages` 内联同逻辑）、面板扫描与右键单图推送提交 `pageTitle` 前均清理；历史已入库的 `chrome-push` 图片标题不受代码修复影响，需要另行清理。
- **测试**：headless 模拟验证 `cleanPageTitle` 对 `(1) 雪＊ (@yukisakura123) / X`、`（3） 标题`、`[12] 标题`、普通标题的处理，以及推送 manifest 的 `pageTitle` 不再带 `(1)` 前缀。

## 2026-12-23 · Chrome 扩展 0.5.13（底部操作栏：结果信息移到按钮下方整行显示）

- 底部 footer 改为上下两行：第一行按钮（保存到本地 / 推送到 Wallora）右对齐，第二行结果/状态信息（如「已推送：新入队 14，重复跳过 100；入库 14，失败 0；已取消 114 张已提交项的勾选」）占满整行并按宽度自动换行，不再和按钮挤在左侧。
- 状态信息为空时不占额外高度；headless 测试验证结果区域位于按钮下方（resultTop ≥ buttonBottom）且宽度占满底部整行。

## 2026-12-23 · Chrome 扩展 0.5.12（推送前并发抓取图片字节，显示进度）

- **问题**：选择 100 张图片推送耗时 1 分多钟。主要原因之一是扩展原先逐张串行调用 `chrome.scripting.executeScript(captureImageBytes)` 在页面内 `fetch` 图片字节，100 张按每张 0.5~1 秒计算就会耗时 50~100 秒；单张图片 fetch 也没有超时保护，慢图会拖住整批。
- **改版**：新增 `capturePickedFiles` 以最多 6 个并发 worker 抓取勾选图片字节（单张失败自动回退 URL 模式），抓取过程每 5 张更新提示「正在抓取图片字节 x/N…」，抓取完成后显示「正在上传并入库 N 张图片（服务端处理中，请稍候）…」；`captureImageBytes` 的每次 fetch 增加 15 秒 AbortController 超时。
- **测试**：headless 模拟 12 张、单张 60ms 延迟场景，实测并发上限 6、总耗时约 339ms（串行理论约 720ms），一次 multipart 请求提交 12 张并正确清空成功项勾选；原有扫描/清除/帮助等回归测试通过。
- **服务端说明**：100 张总耗时还取决于服务端工作线程 `wallora.ingest.worker-threads`（默认 4，可用 `WALLORA_INGEST_WORKERS` 调整，建议不超过数据库连接池）与单张图片元信息解析/存储耗时；派生图已异步生成不阻塞推送响应。

## 2026-12-23 · Chrome 扩展 0.5.11（从此处扫 / 继续向下扫描后停留在扫描位置）

- **问题**：此前扫描结束后统一恢复原滚动位置（为了不把用户留在页底），导致从手动滚动位置点「从此处扫」时，页面先向下扫描、结束时又突然跳回起点，看起来像向上回去且不清楚扫描方向。
- **调整**：`scanPageImages` 增加 `keepScrollPosition`（`fromCurrent` 与 `resumeFrom` 为 true）：扫描结束后不恢复原滚动位置，停留在本次扫描到的位置（到底则为页面底部，超时则为最后一段位置）；「重扫」仍从顶部开始并恢复原滚动位置。提示文案明确为「正在从此处向下扫描…」「从此处向下扫描完成 / 继续向下扫描完成」，超时停下时提示「已停在扫描位置，可继续向下扫」，到页面底部提示「已到页面底部」。
- **测试**：headless 模拟验证从此处扫/继续扫结束后滚动条停在新位置（不再跳回起点），重扫仍恢复原位置，以及并发取消、清除结果、帮助说明等回归用例通过。

## 2026-12-22 · Chrome 扩展 0.5.8 / 0.5.9 / 0.5.10（拆分「清除筛选」与「清除结果」，清除筛选紧跟网址）

- **筛选区「清除筛选」**：原「清除」移至筛选药丸之后，改为虚线药丸「清除筛选」，仅清空尺寸 / 类型 / 网址筛选并恢复默认方形布局，不影响扫描结果与勾选；无生效筛选时禁用；结果栏提示「已清除筛选并恢复默认布局」。0.5.9 曾压缩窄侧边栏（< 520px）下筛选药丸与按钮内边距以塞进同一行；0.5.10 已还原药丸原始尺寸，宽面板时「清除筛选」在网址后同一行，窄侧边栏放不下时自动换行到下一行左侧、位于扫描操作按钮之前。
- **操作区「清除结果」**：扫描操作区新增「清除结果」，清空当前扫描列表、勾选、截断与继续状态（不影响网页和已推送图片），汇总栏提示「已清除扫描结果，可手动滚动页面后点『从此处扫』」；之后手动滚动页面点「从此处扫」即可从空列表重新开始，列表为空时按钮禁用。
- **帮助说明**：功能说明悬浮层拆分介绍「清除筛选」与「清除结果」，并补充清空后配合「从此处扫」的使用方式。
- **测试**：headless 模拟验证两个按钮的位置/文案/禁用态、清除筛选与清除结果互不影响、清除结果后「从此处扫」从空列表重新扫描；帮助与扫描/推送回归通过。

## 2026-12-22 · Chrome 扩展 0.5.7（修复筛选/清除按钮被菜单遮挡不生效）

- **问题**：筛选下拉选中单选项后菜单没有自动收起，绝对定位的菜单层覆盖了旁边的操作按钮，导致点击「清除」等按钮无响应；同时「清除」原先只清尺寸 / 类型 / 网址，不重置布局，且没有操作反馈。
- **修复**：尺寸 / 类型 / 布局单选项选中后自动关闭菜单；网址 / 至少宽高输入框按 Enter 收起菜单；`.bar-actions` 层级提到筛选菜单之上，菜单展开时也能点到「重扫 / 继续 / 从此处扫 / 清除」；`resetFilters` 一并把布局恢复为默认方形并写入扩展存储、关闭所有筛选菜单，结果栏提示「已清除全部筛选并恢复默认布局」。
- **测试**：headless 模拟验证类型/布局/尺寸/网址同时生效后点击「清除」（含网址菜单保持打开的场景）全部恢复默认、菜单收起、勾选不变；帮助/扫描/推送用例回归通过。

## 2026-12-22 · Chrome 扩展 0.5.6（顶部功能说明按钮，按钮更名「从此处扫」）

- **功能说明悬浮层**：顶栏新增问号图标按钮（`helpButton`），点击打开浮层介绍重扫、继续、从此处扫、清除、筛选与布局、推送与继续采集、取图方式、设置与面板；与设置气泡/筛选菜单互斥，点击空白处或按 Esc 关闭。
- **按钮更名**：原「当前位置」更名为「从此处扫」，扫描过程提示与结果文案同步改为「从此处扫描完成 / 失败」，功能不变（从手动滚动到的页面位置向下扫描并合并到现有列表）。
- **测试**：headless 模拟验证帮助按钮打开/关闭、与设置气泡互斥切换、Escape 关闭、按钮文案及原有扫描/推送用例回归通过。

## 2026-12-22 · Chrome 扩展 0.5.5（从当前滚动位置扫描，适配无限滚动刷新续采）

- **从当前位置扫描**：筛选栏新增「当前位置」按钮，`scanPageImages` 新增 `{ fromCurrent: true }`：从页面当前滚动位置（而非顶部）开始向下分段滚动扫描并恢复原滚动位置，结果合并进现有列表（按 URL 去重、保留已有勾选与过滤条件），随后仍按需显示「继续」直至底部。解决无限滚动页面刷新后无法回到旧扫描位置续扫的问题。
- **扫描互斥**：页面侧用 `window.__walloraActiveScanId` 标记当前扫描；新扫描启动后旧扫描在下一个分段检查点退出且不恢复滚动位置，避免自动重扫/手动「当前位置」/「继续」并发抢滚动条。
- **测试**：headless 模拟验证 `fromCurrent` 从当前滚动位置直接下扫（不回顶部）、合并去重与勾选保留、「当前位置」按钮交互，以及并发扫描取消；既有布局、面板模式、长页扫描、推送清理用例回归通过。

## 2026-12-22 · Chrome 扩展 0.5.4（继续扫描与推送后自动清理勾选）

- **继续扫描**：长页首次扫描超过约 15 秒上限未到底部时，筛选栏在「重扫」旁显示「继续」按钮。`scanPageImages` 新增 `resumeFrom` 参数，从上次扫描最后视口的顶部接续向下滚动（保留一屏重叠避免漏图），结束后仍恢复原滚动位置；弹出层合并新扫描结果时保留已扫描列表与勾选，仅追加新发现的去重图片，到页面底部后自动隐藏「继续」。「重扫」仍从页面顶部开始。
- **推送后勾选清理**：`shared.js` 新增 `sha256Hex`，扩展按服务端幂等键算法（bytes 模式 = 字节 SHA-256；URL 模式 = `pageUrl + "\n" + originalUrl`）匹配响应中的 `failures[].externalId`；推送完成后自动取消成功/重复跳过条目的勾选，仅失败条目保持勾选并可直接重试，结果栏提示取消与保留数量，便于在同一列表中分批继续勾选推送。
- **测试**：headless 模拟验证「继续」按钮显隐、`resumeFrom` 传递与合并去重、勾选保留、推送自动清理（失败项保留）以及长页续扫从上一屏顶部接续；既有布局/面板模式/扫描回归测试通过。

## 2026-12-22 · Chrome 扩展 0.5.3、WebP/AVIF 派生图与 Push/图源加固

- **Chrome 扩展（`apps/chrome-extension/`，0.5.3）**
  - **面板模式**：默认 Chrome 原生 Side Panel；设置气泡新增「面板显示方式」，可切换为独立浮动弹窗（`walloraPanelMode=sidepanel|popup`）。后台 Service Worker 通过 `chrome.action` / `sidePanel.setPanelBehavior` / `windows.create` 动态控制（切换后下次点击图标生效）；浮动面板用 `?tabId=` 绑定打开时的目标页，再次点击图标复用已有窗口并更新目标，不随其他标签页切换。
  - **布局与筛选**：方形 1:1、竖图 3:4、宽图 16:10（窄侧边栏下方图 3 列方形 / 竖图 2 列 / 宽图 1 列，修复方形与竖图显示一致）；尺寸（小/中/大/至少 + 自定义宽高，自动记忆）、类型、网址关键词/正则/排除筛选；工具图标显隐筛选栏；中文标签；卡片尺寸/格式角标；悬停在新标签页打开或下载到本地；底部「保存到本地」「推送到 Wallora」。
  - **长页扫描与重扫**：每次从页面顶部按约 85% 视口高度分段向下滚动（`instant`，每段 120ms，上限 15 秒 / 300 段）触发懒加载，结束后恢复原滚动位置；超时/未到底部在顶部提示截断，结果最多 800 条；同页重扫保留仍存在的勾选项，切换页面清空。
  - **地址升级规则**：`shared.js` 的 `IMAGE_URL_RULES` 覆盖 X/Twitter、微博、百度贴吧（不改写、优先 `img.src`）、微信公众号、知乎、Bilibili、小红书、Pinterest、Reddit、Unsplash、Pexels、Pixabay、Threads/Instagram；未命中站点原样使用。
  - **推送**：每次提交**一个** `POST /api/admin/push` multipart 请求（`manifest` + `file0..N`），单批上限 200 张；服务地址、令牌、布局、面板模式与尺寸筛选保存在 `chrome.storage.local`；权限最终为 `activeTab / scripting / contextMenus / storage / downloads / sidePanel / tabs`，`host_permissions` 为 `http://*/*` 与 `https://*/*`（移除重叠的 `optional_host_permissions`）；`WebConfig` CORS 加入 `chrome-extension://*` 修复 403。
- **Push 后端加固**
  - 元信息 / JSON 快照 / 推送 payload 统一剔除 NUL 与 C0 控制字符（保留 `\t\n\r`），修复 PostgreSQL jsonb `22P05` 导致入库失败；
  - 暂存文件 `push/staging/{sha256}` 在条目处理成功的事务 `afterCommit` 后删除，缺失暂存的 `pending` 行记录原因并跳过；`PushResult.failures` 回传失败条目原因，扩展端汇总展示；重复推送输出 INFO 日志，全部重复也写入 `skipped` 批次；
  - 重试：`pending` 且 `last_error` 非空的条目再次推送时覆盖参数/暂存字节并重新入队，触发批次重试；`ImageDimensions` 增加 WebP（VP8X/VP8L/VP8）与 AVIF/HEIC（ISO BMFF `ispe`）尺寸解析，解决 QQ CDN AVIF 入库报「无法识别图片格式」。
- **派生图 WebP/AVIF 支持**：`wallora-pipeline` 引入 `com.twelvemonkeys.imageio:imageio-webp:3.12.0`（纯 Java WebP 解码）；新增 `ImageDerivativeDecoder`，ImageIO 无法解码的原图（如 AVIF）回退调用可配置的 `ffmpeg` 转 PNG（`wallora.image.ffmpeg-path` / `WALLORA_IMAGE_FFMPEG`，`wallora.image.ffmpeg-timeout-seconds` 默认 30s）；未安装 ffmpeg 时仅 AVIF 派生图失败并告警，可用 `POST /api/admin/images/derivatives/backfill` 为历史缺失图片补齐 thumb / blur。
- **图源官网**：Flyway V21 为 `ingest_sources` 增加 `homepage_url` 并回填内置/预置图源官网；管理端图源列表新增「官网」列（「访问官网」入口）与编辑表单字段（仅 http/https，空串清除）。
- **安卓端**：`RemoteImage` 改用 `ImageDiskCache` 读取字节 + 标准 `Image.memory` 渲染（修复自定义 ImageProvider 在真机不回调首帧导致首页长时间停留在模糊占位），保留 `blurDataUrl` 模糊占位与失败回退；列表使用 `thumbUrl`，详情/全屏使用原图 `imageUrl`（占位/回退 `thumbUrl`）。
- **测试**：新增 `ImageDerivativeDecoderTest`、`ImageDerivativeServiceTest` WebP/AVIF 用例、`PushIngestServiceTest` 失败待处理重试用例；扩展 headless 模拟验证布局比例、面板模式设置/后台行为、长页分段滚动、同页重扫保留勾选与截断提示。

## 2026-12-22 · 取消 preview 预览档（原图直接承担详情/全屏）

- **结论**：`preview`（最长边 1280，均值约 150KB）与 `original`（均值约 308KB、长边均值 1603）重复，且详情页/全屏本就以原图为最终目标；取消 `preview` 档后详情、全屏、灯箱直接用原图，加载期间用已缓存的 `thumb`（960）占位、失败回退 `thumb`。
- **后端**：`ImageDerivativeService` 只生成 `thumb`（960）与 `blur`（20），链路改为 原图 → thumb → blur；移除 `ImageFile.VARIANT_PREVIEW`、`ImageAssetService.previewKey`、`ImageAssetUrls.previewUrl`、`ImageDetailView.previewUrl`；`ImageObjectCleanup` 额外清理历史 `preview.jpg` 遗留文件；新增 `V25__drop_preview_variant.sql` 删除 `cms_image_files` 中 `variant='preview'` 记录。
- **收益**：每张图少一次 1280 缩放 + JPEG 编码，派生存储从 3 档降为 2 档（缩略图 + 模糊占位）；代价是首次打开详情加载原图（约 150KB → 300KB），换来直接高清且请求更少。
- **契约/前端**：`contracts/openapi.yaml` `ImageDetailView` 移除 `previewUrl` 并重生成管理端/门户端 `api-types.ts`；门户灯箱 `detail.imageUrl` 优先；移动端 `ImageDetail` 移除 `previewUrl` / `displayImageUrl`，详情与全屏回退/占位改用 `thumbUrl`。
- **测试**：`ImageDerivativeServiceTest` 更新为 thumb+blur 断言；全量 `mvn -o test`、`flutter analyze/test`、门户与管理端构建通过。

## 2026-12-22 · 采集/推送并行化（多线程工作池）

- **问题**：`POST /api/admin/push` 单请求内同步串行处理每条候选（取图 → 元信息 → 派生图三档缩放编码 → 落库），整批包在一个长事务里，单张约 1.5s，30 张推送实测需 50–70s。
- **改造**：`IngestPipeline` 拆为「短事务编排 + 并行条目处理」：新增 `IngestWorkerPool`（`wallora.ingest.worker-threads` / `WALLORA_INGEST_WORKERS`，默认 4，范围 1–16）与 `IngestItemProcessor`（单条独立事务）；`IngestTransactions` 封装 `REQUIRES_NEW` 事务边界；候选先按发现顺序预扫描（已入库跳过、不占 limit），再把待处理候选提交线程池，最后在短事务内汇总批次与图源同步时间。MDC（requestId / userId）传入工作线程；线程池拒绝时退化为主线程执行。
- **派生图后台化（关键提速）**：JDK ImageIO 解码渐进式 JPEG 单张约 0.9–1.1s，原先在推送请求内同步生成三档派生图，且整批一个长事务。现改为图片事务提交后由 `ImageDerivativeScheduler` 后台线程池异步生成（`wallora.ingest.derivative-threads` / `WALLORA_INGEST_DERIVATIVE_THREADS`，默认 2；生成失败只告警，可用 `POST /api/admin/images/derivatives/backfill` 幂等补齐）。`ImageDerivativeService` 同时把三档生成顺序改为 preview(1280) → thumb(960，取自 preview) → blur(20，取自 thumb)，避免每档都从原图重复逐级折半。
- **标签并发**：自动标签改为图片事务提交后串行关联（`TagService.attachAuto` 独立事务），避免并行入库同时创建同名标签触发 `(name, type)` 唯一约束冲突；失败只告警。
- **实测**（真实库 + 本地静态图 URL 模式，8 张渐进式 JPEG）：单线程旧版 11.18s → 4 线程（同步派生）5.40s → 4 线程 + 后台派生 **1.45s**；后台 8 张派生图约 10s 内全部补齐（`preview/thumb/blur` 各 1 条）。测试数据已清理。
- **测试**：`IngestPipelineTest` 新增并行栅栏用例（4 条目等待 4 线程同时进入 acquire 才能通过）与单条失败隔离用例；新增 `ImageDerivativeSchedulerTest`（入队不阻塞、异常吞掉只告警）；`ImageDerivativeServiceTest` 适配新生成顺序；全量 `mvn -o test` 通过。

## 2026-12-22 · 日志体系与模块异常工具类

- **日志基础设施**：新增 `logback-spring.xml`（统一格式 `时间 级别 [req=requestId] [uid=userId] [线程] 类名 - 消息`）；`application.yml` 日志级别改为 `${WALLORA_LOG_LEVEL:INFO}`（设 `TRACE` 可打开全链路排查）；`RequestIdFilter` 输出请求开始/结束（TRACE）与慢请求 >2s（WARN）；`JwtAuthFilter` 写入/清理 MDC `userId` 并记录无效令牌（DEBUG）与认证通过（TRACE）；`PermissionInterceptor` 记录权限拒绝/缺少注解（WARN）与放行（TRACE）；`GlobalExceptionHandler` 按 4xx WARN / 5xx ERROR / 堆栈 TRACE 记录业务异常，并补充参数校验与 `IllegalArgumentException` → 400 兜底。
- **业务日志补齐**：账号（登录成功/失败、刷新令牌、令牌签发/校验）、内容（图片更新/批量/删除、分类/标签/首屏精选/词库变更、公开查询与详情 trace、标题生成失败 warn）、采集（任务执行、手工触发、候选发现/跳过/无新增 trace、适配器列表与目录扫描 trace）、存储（路由/本地/S3 读写 trace、配置保存与切换 info、同步完成 info/失败 warn、读写失败 error）、配额权益 trace。
- **异常工具类与错误码**：新增 `ErrorFactory` 与模块静态工厂 `CommonException` / `AccountException` / `ContentException` / `IngestException` / `PipelineException` / `StorageException` / `QuotaException`；新增错误码 `CONTENT_BAD_REQUEST(42200)` / `INGEST_BAD_REQUEST(43200)` / `ACCOUNT_BAD_REQUEST(44200)` / `STORAGE_BAD_REQUEST(45200)` / `STORAGE_IO_FAILED(45201)`；96 处 `IllegalArgumentException` 与 32 处 `BusinessException` 全部迁移到模块工厂（原错误码保持兼容；以 `IngestException.illegalArgument("分页游标非法（应为页码/偏移量）", cursor)` 为例）；`wallora-ingest` / `wallora-quota` 补充 `wallora-common` 依赖。
- **测试与验证**：新增 `ErrorFactoryTest`、`IngestExceptionTest`、`GlobalExceptionHandlerTest` 参数/错误码用例；`mvn -o test` 全绿（含 ArchUnit 模块边界）；17081 实例以 `WALLORA_LOG_LEVEL=TRACE` 实测：`X-Request-Id` 贯穿请求开始/结束、公开列表/首页查询与存储读取 trace，登录失败输出 `AuthService` WARN + `GlobalExceptionHandler` WARN（401）及 trace 堆栈。文档新增 `docs/development/logging-and-errors.md` 并更新 `docs/README.md`。

## 2026-12-22 · 修复 APP 图片发虚：缩略图升级到 960 + 失败回退原图（0.1.5+6）

- **原因**：首版派生图把 `thumb` 最长边压到 480（竖图仅 320×480），而手机双列瀑布流卡片约 500px、首页精选条约 700px 物理像素宽，被放大 1.5~2 倍以上，整屏看起来都发虚。
- **后端**：`ImageDerivativeService` 的 `thumb` 最长边 480 → 960（JPEG q0.78；竖图 640×960），文件名改为 `thumb-960.jpg`（路径变更让客户端自动跳过旧磁盘缓存，无需清缓存）；`backfill` 增加 `force` 参数用于按新规格全量重生成并清理旧 `thumb.jpg`。`ImageFile.THUMB_FILE_NAME` 常量 + `ImageDerivativeServiceTest` 同步（新增 force 重生成用例）。
- **回填**：`POST /api/admin/images/derivatives/backfill?force=true` 重生成 111 张（36 张 AVIF 仍跳过）：缩略图平均宽 697px、平均 83.9KB、最大 166KB。
- **安卓端**：`RemoteImage` 改为有状态组件，新增 `fallbackUrl`：缩略图 / 预览图加载失败自动回退原图并淡入，两者都失败时显示不透明底色 + 破图图标（不再停留在模糊占位）；列表 `cacheWidth` 640、精选条 768。
- **发布**：版本 `0.1.5+6`，APK 已发布到 `/wallora-update/latest.json`；旧 0.1.4 安装包无需重装即可立即看到清晰缩略图（仅需刷新页面/重进首页），升级 0.1.5 后额外获得失败回退兜底。
- 文档：`docs/api/public-content.md`、`docs/api/admin-content.md`、`contracts/openapi.yaml` 同步缩略图尺寸与 `force` 参数。

## 2026-12-22 · 修复 Flutter/Android 环境变量持久化

- 迁移后仅 `ANDROID_HOME` 写入了用户环境变量，`flutter` 不在 PATH：用户 `Path` 追加 `D://devtools//flutter_sdk//flutter//bin`、`D://devtools//android_sdk//platform-tools`；新增用户变量 `PUB_CACHE=D://devtools//pub_cache`、`PUB_HOSTED_URL=https://pub.flutter-io.cn`、`FLUTTER_STORAGE_BASE_URL=https://storage.flutter-io.cn`。
- 新进程验证：`flutter` → 3.50.3 / Dart 3.14.3，`adb` 可用，`flutter pub get` 正常；`apps/mobile/README.md` 补记环境变量说明。

## 2026-12-22 · 发布安卓端 0.1.4 (5)（缩略图 / 磁盘缓存 / 模糊占位）

- 版本号提升：`apps/mobile/pubspec.yaml` → `0.1.4+5`，`AppConfig.appVersion` → `0.1.4`。
- 构建 `flutter build apk --debug --dart-define=WALLORA_API_BASE=http://192.168.0.100/wallora`，经 `tools/publish-mobile-update.mjs` 发布到 `D:/devtools/nginx-1.13.6/html/wallora-update/`（168,476,911 字节，SHA-256 `3e52c336...`）；清单 `/wallora-update/latest.json` 经 `192.168.0.100` 访问返回 200。
- 推荐手机操作：先安装 0.1.4 新包（或旧包设置页「检查更新」收到 0.1.4），完成后入口保留为 0.1.4 (5)。

## 2026-12-22 · 图片三档派生（缩略图/预览图/模糊占位）与 APP 加载优化

- **后端派生管线**：新增 `ImageFile` 实体（复用 `cms_image_files`）与 `ImageDerivativeService`（`wallora-pipeline`）：入库时用 JDK ImageIO 生成 `thumb`（最长边 480，JPEG q0.78）、`preview`（最长边 1280，q0.82）、`blur`（最长边 20，q0.45），写入原图同目录的 `thumb.jpg / preview.jpg / blur.jpg` 并登记；单张失败只告警不影响入库。新增 `POST /api/admin/images/derivatives/backfill`（`images:write`，幂等）。删除图片时同步清理派生文件。
- **接口字段**：`/api/v1/images`、`/api/v1/home-hero`、`/api/v1/favorites` 的卡片增加 `thumbUrl`、`blurDataUrl`；详情增加 `previewUrl`、`thumbUrl`、`blurDataUrl`（`imageUrl` / `downloadUrl` 仍为原图）；新增 `ImageAssetService`（只读批量取 key，避免 N+1）与 `ImageAssetUrls`（签名 + blur data URL 内联缓存）。OpenAPI 与两端 `api-types.ts` 同步。
- **门户 Web**：列表卡片与首屏精选改用 `thumbUrl ?? imageUrl`，灯箱优先 `previewUrl`，下载仍走原图。
- **安卓端**：`RemoteImage` 改用带磁盘缓存的 `DiskCachedImageProvider`（`ImageDiskCache` 按去签名 URL 缓存字节，放在 App cacheDir/`wallora_images`，200MB 上限启动异步裁剪，并发同 URL 合并下载，设置页「清缓存」一并清理）；新增 `blurDataUrl` 模糊占位（`ImageFiltered` 高斯模糊 + 主色底），原图/预览淡入前先显示模糊图；列表/首页精选用 `thumbUrl`（`cacheWidth` 600/700），详情与全屏查看用 `previewUrl`（`cacheWidth` 1080），保存/壁纸仍用原图下载；首页先渲染图片列表再补精选条与分类。原生桥新增 `getCacheDir`。
- **数据回填与实测**：临时实例调用回填 147 张图，成功 111 张（36 张 AVIF 原图 JDK 无法解码，跳过并回退原图）；派生文件统计 thumb 平均 31KB / 最大 57KB，preview 平均 118KB / 最大 207KB，blur 约 0.7KB。首页首批 24 张原图合计 51.8MB → 缩略图合计 783KB（下降 98.5%）；列表 JSON 约 38KB（含 24 条 blur data URL）。
- 质量：后端 `mvn test` 全绿（新增 `ImageDerivativeServiceTest` 3 例，更新控制器与管道测试）；安卓 `flutter analyze` 0 issue、`flutter test` 26 项通过；门户端 `npm run build` 通过。

## 2026-12-22 · 首页入场文案调整与本地目录定时增量扫描

- **门户首页入场文案**：门户首屏 eyebrow `CURATED WALLPAPER · 本地演示画廊` 与安卓启动页副标题 `CC0 艺术 · 天文 · 极简壁纸` 统一改为「精美图片」。
- **本地目录定时增量扫描**：
  - `IngestPipeline` 新增 `runScheduled(sourceKey, query, limit)`：先发现候选并过滤已成功条目，**无新增时返回 `null`、不创建批次与执行日志**，避免每轮轮询产生空批次刷屏；有新增时继续按 `limit` 增量入库。`IngestScheduler` 改用该方法（无新增只记 debug 日志）。
  - `application.yml` 的 `wallora.ingest.schedule` 间隔默认由 1800 秒调整为 300 秒（5 分钟，可用 `WALLORA_INGEST_SCHEDULE_INTERVAL_SECONDS` 覆盖），首轮延迟 `WALLORA_INGEST_SCHEDULE_INITIAL_DELAY_SECONDS`（默认 60 秒）。
  - 数据调整：`local-scan` 本地目录源路径改为 `C:/Users/su_ch/Pictures/AI` 并开启 `sync: {enabled: true, limit: 20}`；新建采集任务「本地目录增量采集（Pictures/AI）」（`local-scan`，最多 20 条）。
- 质量：后端 `mvn -o test` 全绿（新增 `IngestPipelineTest` 定时无新增/有新增两例、`IngestSchedulerTest` 空轮次样例）；管理端、门户端 `npm run build` 通过；17081 实例实测 5 秒首轮即自动识别新增 `jpg` 并上架（图 121），后续无新增 tick 不产生批次，手动执行任务生成关联 `taskId=7` 的对照日志。

## 2026-12-22 · 首屏精选放宽到 10 张（PC 取前 3 张、APP 展示全部）

- **后端（`HomeHeroService`）**：原 `MAX_SLOTS = 3` 拆为 `PC_SLOTS = 3`（门户 PC 首屏固定槽位数 / 自动补齐下限）与 `MAX_ITEMS = 10`（最多可配置张数）；`publicHero()` 返回按配置顺序的全部生效图片（最多 10 张），仅当生效图片不足 3 张时用最新上架补齐；`save()` 上限改为 10 张（重复 / 超过 10 张仍返回 400）。
- **管理端接口**：`GET/PUT /api/admin/home-hero` 的 `maxSlots` 语义改为可配置上限（10），并新增 `pcSlots`（3）；`contracts/openapi.yaml` 与两端 `api-types.ts` 同步。
- **管理端页面（`HomeHeroPage`）**：槽位由固定 3 个改为「已选图片 + 1 个添加位」（最多 10 个），第 3 个之后插入「仅 APP 展示」分隔行与紫色 `仅 APP` 标签；页面改为可纵向滚动以容纳多行槽位；更新页面描述、统计文案与展示规则说明。
- **门户 Web**：首页主视觉固定 3 个错落槽位，`heroImages` 取接口结果前 3 张（`.slice(0, 3)`），超过 3 张不影响版式。
- **Android**：首页「编辑精选」横向条本身即按列表渲染，无需改动，自动展示全部已配置图片。
- 质量：`HomeHeroServiceTest`（新增 5 张配置返回 5 张且不触发补齐）、`HomeHeroControllerTest` 通过；管理端与门户端 `npm run build` 通过。

## 2026-12-22 · 「首页主视觉」更名「首屏精选」与命名词库主题条单行横向滚动

- **更名**：管理端菜单 / 页面标题 / 面包屑 / 提示文案 / 权限点显示名（权限 key 仍为 `home:manage`）统一由「首页主视觉」改为「首屏精选」；接口路径（`/api/v1/home-hero`、`/api/admin/home-hero`）、前端路由 `/content/home-hero` 与 `cms_home_hero_slots` 表名保持不变。同步更新 `PermissionCatalog`、`contracts/openapi.yaml` 与两端生成的 `api-types.ts`、`README.md` / `docs/README.md` / `apps/admin-web/README.md` / `docs/api/admin-content.md` / `docs/api/public-content.md`、删除确认文案与 `ui-smoke.mjs`。
- **命名词库主题条**：`.lex-theme-strip` 由 `grid auto-fill`（主题多时折成多行、挤压下方词条表格）改为 `flex` 单行横向滚动（细滚动条 + 滚动吸附 + 悬停滚轮转横向滚动），主题再多也只占一行高度；移除 640px 断点的两列网格覆盖，`TitleLexiconPage` 主题条增加 `onWheel` 横向滚动处理。
- 质量：管理端 `npm run build`、门户端 `npm run build` 通过；无头浏览器验证菜单/标题已为「首屏精选」且无旧文案残留；命名词库 9 个主题及强制 117 张卡片时均为单行（高度 143px 不变）、横向滚动与滚轮可用、页面无全局滚动、控制台零错误。

## 2026-12-22 · 采集任务定义、执行与执行日志拆分

- **数据模型（Flyway V20）**：新增 `ingest_tasks`（任务定义：`name` / `source_id` / `query` / `category_id` / `max_items` / `enabled` / `last_run_at` / `last_batch_id`）与 `ingest_batches.task_id`（执行日志关联任务）；`IngestBatch.start(...)` 增加带 `taskId` 的重载，`IngestPipeline.run(...)` 增加带 `taskId` 的重载。
- **任务服务与接口**：新增 `IngestTask` / `IngestTaskRepository` / `IngestTaskService` 与 `AdminIngestTaskController` —— `GET/POST /api/admin/ingest/tasks`、`PUT/DELETE /api/admin/ingest/tasks/{id}`、`POST /api/admin/ingest/tasks/{id}/run`。执行任务按任务保存的图源 / 检索词 / 分类 / 最多处理条数同步跑一次采集，回写 `lastRunAt`、`lastBatchId`；任务列表附带图源 / 分类名称与最近执行摘要 `lastRun`。停用任务不可执行（400）、停用图源拒绝（409）。
- **运行采集自动生成任务**：`POST /api/admin/ingest/runs`（页面「运行采集」）改为先自动创建任务（名称形如 `图源 · 检索词/全量 · MM-dd HH:mm`）再执行，生成的执行日志携带 `taskId` / `taskName`；`GET /api/admin/ingest/batches` 返回这两个字段（定时 / 推送批次为空；删除任务后历史日志保留且 `taskName` 为空）。
- **管理端采集任务页重构**：拆为「任务列表」与「执行日志」两个视图；任务列表支持新建 / 编辑 / 启停 / 删除 / 执行（执行后自动打开采集结果抽屉）/ 查看该任务日志；执行日志支持按任务（含「未关联任务」）与图源筛选；顶部统计卡改为任务数 / 执行日志数 / 累计入库 / 失败条目；快速「运行采集」卡片保留并提示会自动生成任务。新增 `TaskFormModal`、`TaskTable`、`BatchLogTable` 组件与 `.ingest-view-bar` 样式。
- **OpenAPI 与文档**：新增任务接口与 `TaskView` / `CreateIngestTaskRequest` / `UpdateIngestTaskRequest` schema，`BatchView` 增加 `taskId` / `taskName`，重新生成管理端 `api-types.ts`；更新 `docs/api/admin-ingest.md` 与冒烟脚本采集段（切执行日志校验表格内滚动、运行采集后校验自动生成任务）。
- 质量：后端 `mvn test` 全绿（新增 `IngestTaskServiceTest` 18 项、`AdminIngestTaskControllerTest` 6 项，更新 `IngestAdminServiceTest`）；管理端 `npm run build` 通过；17081 临时实例端到端 25 项接口校验 + 无头浏览器走通新建任务 → 执行 → 结果抽屉 → 任务日志筛选 → 删除（页面无全局滚动、控制台零错误）。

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
