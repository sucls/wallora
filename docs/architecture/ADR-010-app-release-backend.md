# ADR-010：应用发布后台化（APK 版本由后端管理，nginx 仅作公共服务）

- 状态：已采纳（2026-12-23）
- 关联：ADR-009（统一采集与元信息）、`docs/product/plan.md` v1.4.49、Flyway V26

## 背景

此前安卓 APK 的打包与分发链路为：本地 `flutter build apk` → `tools/publish-mobile-update.mjs` 复制 APK 与生成 `latest.json` 到 nginx 静态目录 `D:/devtools/nginx-1.13.6/html/wallora-update/`；nginx 80 同时承担 API 反代、静态更新清单与安装包托管。问题：

1. nginx 是公共服务，不应承载单一项目的发布状态与文件；
2. 发布依赖本机目录、手工拷贝与 nginx 配置，无法在管理端查看历史、下线或回滚；
3. 已安装 App 的检查更新地址硬编码为同主机标准端口根路径 `/wallora-update/latest.json`，迁移时必须保持兼容。

## 决策

- 新增限界上下文模块 `modules/wallora-release`（表 `sys_app_releases`，V26），APK 字节经 `StorageService` 写入对象键 `releases/android/{channel}/{versionCode}/wallora-android.apk`，数据库只存 key、大小、SHA-256、更新说明与状态。
- 同 `platform + channel` 下最多一条 `PUBLISHED` 记录（数据库部分唯一索引），发布/回滚通过归档旧版本 + 激活目标版本完成；`versionCode` 必须严格递增，避免客户端降级。
- 管理端新增「应用发布」页与 `releases:manage` 权限点：上传 APK、发布、下线、回滚、下载历史包；清单支持 `forceUpdate` 与 `minVersionCode`（单渠道全量，预留多渠道字段 `channel`）。
- 兼容路径 `/wallora-update/latest.json`（平铺 JSON，非 ApiResponse 包装）与 `/wallora-update/wallora-android.apk` 由后端直接提供，nginx 统一经 `/wallora/` 去前缀反代（不托管静态目录）；另提供标准 API `/api/v1/app/releases/latest` 与不可变历史下载 `/api/v1/app/releases/{id}/download`。
- `tools/publish-mobile-update.mjs` 走后台发布接口（支持 `--build` / `--api` / `--release` / `--apk`），不再提供写 nginx 静态目录的模式。
- 历史版本保留数由 `wallora.release.max-history`（默认 20）控制，超出时清理最旧的非发布版本及其 APK 对象；`wallora.release.max-bytes` 默认 512MB。

## 取舍

- **兼容优先**：清单 JSON 保持旧字段同构，新增字段仅追加；已安装 0.1.5–0.1.8 客户端无需发版即可从后台清单升级。
- **文件存储**：优先复用 `StorageService` 而非独立文件目录；`local` provider 由后端直接下发字节，切到 `s3` 时 302 到预签名下载地址，nginx 不感知存储实现。
- **多渠道**：首版仅 `default` 渠道全量，但数据模型与接口预留 `channel`，后续扩展无需迁移。
- **强制更新**：清单标记 `forceUpdate` / `minVersionCode`，待客户端版本支持后生效；强制升级逻辑由客户端执行，服务端不阻断旧包浏览。

## 影响

- 新增模块 `wallora-release`、Flyway V26、权限点 `releases:manage`、管理端菜单「系统管理 → 应用发布」；
- nginx 配置移除 `alias html/wallora-update/`，模板见 `deploy/nginx-wallora.conf`；
- 发布流程不再依赖 nginx 静态目录与管理员权限，可迁移到任意反代入口。

## 后续调整（2026-12-23）

- 新版客户端检查更新与下载地址改为跟随服务端基址（保留端口与路径前缀），经 `/wallora/` 去前缀后命中后端 `/wallora-update/*`；nginx 不再单独代理根路径 `/wallora-update/`，硬编码该根路径的旧版 App 不再收到更新提示。
- `tools/publish-mobile-update.mjs` 支持 `--build` 一条命令构建 + 提交：自动查询后台当前最大 versionCode、递增并写回 `apps/mobile/pubspec.yaml` 的 `version`（默认补丁号与 versionCode 同时 +1，`--bump build` 仅升 versionCode，`--version` 显式指定），保证 APK 内部版本与后台版本一致；可从 `.env`/环境变量读取 Flutter 路径、客户端默认服务端地址与管理端令牌或账号；**`--out` 静态目录模式已移除**，nginx 静态 APK 线彻底下线，发布与更新只有后台这一条线。
- nginx 反代收敛为唯一一条规则：`/wallora/` 去前缀反代（覆盖 API、新版更新清单/APK 与管理端 APK 上传，统一 `client_max_body_size 600m`），另保留 `location = /wallora` 的 301。
- 管理端「应用发布」支持从 APK 文件名自动回填版本、归档版本合并为单个发布/回退分发按钮；强制更新/minVersionCode 仍待客户端后续版本接入。
