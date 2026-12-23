# 管理端接口：用户与角色（RBAC）、存储管理

> 需登录账号并具备对应权限点（RBAC：roles / role_permissions，接口注解 `@RequirePermission` + `PermissionInterceptor` 裁决）；响应统一外壳 `{ code, message, data }`。实现位于 `api/auth/AdminUserController`、`api/storage/AdminStorageController`。

## 权限模型（RBAC）

- 权限点目录由后端 `PermissionCatalog` 定义（代码内置，接口动态读取）：`dashboard:view`、`images:read`、`images:write`、`images:batch`、`categories:manage`、`tags:manage`、`title-lexicon:manage`、`sources:manage`、`ingest:read`、`ingest:run`、`users:manage`、`roles:manage`、`storage:manage`；
- `sys_roles` 表存角色（`code` 主键、`name`、`description`、`built_in`、`sort`），`sys_role_permissions` 存角色权限点；内置 `admin`（全部权限，不可删除、权限不可改）与 `user`（无管理端权限）；
- `users.role` 关联角色 `code`；JWT 中携带角色声明，`/api/v1/auth/me` 返回 `permissions: string[]`（管理端据此过滤菜单/页面）；
- `GET /api/admin/**` 由 Spring Security 要求已登录，`PermissionInterceptor` 读取方法/类上的 `@RequirePermission({...})`（any-of）；**未声明的管理接口默认 403 拒绝**；缺权限返回 `403 {"code":40300,"message":"缺少权限: ..."}`；
- 前端菜单与路由按权限点隐藏/守卫，仅作体验优化，后端始终强制校验。

## 用户与角色

### `GET /api/admin/users?q=&role=&status=`（`users:manage`）

- `q`：昵称 / 邮箱 / 手机号模糊搜索（不区分大小写，前端再做一次即时过滤）
- `role`：任意角色编码（如 `admin` / `user` / 自定义角色 `reviewer`）
- `status`：`active` | `disabled`
- 返回按注册时间倒序的账号列表：`{ id, email, phone, nickname, role, roleName, status, createdAt }`（最多 500 条）

### `POST /api/admin/users`（`users:manage`）

管理端直接新增账号（`201 Created`，返回 `AdminUserView`）：

```json
{ "email": "editor@example.com", "phone": null, "password": "strong-pass-123", "nickname": "小编", "role": "editor" }
```

- `email` 与 `phone` 至少填写一个；邮箱/手机号格式与唯一性校验（已存在返回 400）；手机号为中国大陆 11 位；
- `password` 必填，长度 8–64 位，服务端以 Argon2id 哈希存储；
- `role` 可选，缺省 `user`，必须是「角色管理」中已存在的角色编码；
- `nickname` 可选，缺省取邮箱前缀（或「用户 + 手机尾号 4 位」），最长 64 字符；
- 创建后状态为 `active`，可立即登录；后续可在列表里停用、改角色或改昵称。

### `PATCH /api/admin/users/{id}`（`users:manage`）

```json
{ "nickname": "新昵称", "role": "reviewer", "status": "active" }
```

字段均可选（`null` 保持不变）。保护规则（服务层强制）：

- 不能修改当前登录账号自己的角色或状态（可改昵称）→ 400「不能修改当前登录账号自己的角色或状态」；
- 停用管理员或把管理员降级时，若系统只剩 1 个启用中的管理员 → 400「系统至少保留一个启用的管理员账号」；
- `role` 必须是已存在的角色编码；`status` 仅 `active` / `disabled`；昵称 1–64 字符；
- 停用后该账号 refresh token 立即失效，已签发 access token 最迟于 TTL（2h）过期；密码仍为 Argon2id 哈希，不提供查看/重置。

### 角色与权限点接口

| 方法与路径 | 权限点 | 说明 |
|---|---|---|
| `GET /api/admin/roles` | `roles:manage` 或 `users:manage` | 角色列表（含权限点 key 与成员统计）`[{ code, name, description, builtIn, permissions, userCount, activeCount }]` |
| `GET /api/admin/permissions` | `roles:manage` | 权限点目录 `[{ key, group, label, description }]` |
| `POST /api/admin/roles` | `roles:manage` | 新增自定义角色 `{ code, name, description?, permissions? }`；编码 2–32 位小写字母/数字/`-`/`_` 且字母开头，权限点必须合法 |
| `PUT /api/admin/roles/{code}` | `roles:manage` | 修改名称/说明；自定义角色可替换权限点；内置角色若改权限返回 400「内置角色的权限不可修改」 |
| `DELETE /api/admin/roles/{code}` | `roles:manage` | 删除自定义角色；内置角色或仍有账号归属该角色（`users.role=code`）时返回 400 |

## 存储管理

### 背景

`StorageService` 是所有文件读写的唯一抽象：数据库只存 object key，列表/详情/下载地址一律由当前生效提供方现算。

- `provider=local`：本地 `LocalStorageService`，地址为 `/files/**?exp=&sig=`（HMAC 签名，`/files` 控制器按签名校验并下发）；
- `provider=s3`：S3 兼容对象存储（R2 / MinIO / OSS S3 端点），地址为预签名 URL；下载地址使用 `response-content-disposition=attachment`；
- 配置与模式**在线可改并即时生效**：`storage_settings` 单行表保存覆盖项（未填写的字段回落到环境变量），`StorageRuntime` 合并生效配置，`StorageRouter`（Primary `StorageService`）按生效 provider 动态委派，`S3StorageService` 按配置版本号自动重建客户端，无需重启。

### `GET /api/admin/storage`（`storage:manage`）

```json
{
  "provider": "local",
  "localRoot": "E:/projects/platform/wallora/data",
  "localObjects": 84, "localBytes": 21800000,
  "imageObjects": 76, "imageBytes": 21000000,
  "rawObjects": 8, "rawBytes": 5000,
  "s3": {
    "configured": false, "endpoint": "", "region": "auto", "bucket": "",
    "pathStyle": true, "accessKeyHint": "", "accessKeyConfigured": false, "secretKeyConfigured": false
  }
}
```

统计只包含对象存储语义的两个前缀 `images/` 与 `raw/`，不会把 `data/seed/` 等开发素材计入或同步；`s3` 永不回显密钥，只返回 `accessKeyHint` 与是否已配置的布尔值。

### `PUT /api/admin/storage/config`（`storage:manage`）

```json
{ "endpoint": "https://<account-id>.r2.cloudflarestorage.com", "region": "auto", "bucket": "wallora",
  "accessKey": "AKIA...", "secretKey": "...", "pathStyle": true }
```

- 保存在线配置并立即生效（不改变当前 provider）；返回最新 `StorageInventory`；
- `accessKey` / `secretKey` 留空表示保持原值（优先已保存值，其次环境变量）；`bucket` 必填，`endpoint` 非空时须为 http/https；
- 环境变量 `WALLORA_S3_*` 仍作为默认/兜底，部署后不需要改 `.env` 即可在管理端完成配置。

### `POST /api/admin/storage/provider`（`storage:manage`）

```json
{ "provider": "s3" }
```

- `local` / `s3`；立即切换生效、无需重启，返回最新 `StorageInventory`；
- 切到 `s3` 前会校验配置完整并探测目标桶连通性，配置不完整或不可达返回 400 并保留原 provider。

### `POST /api/admin/storage/probe`（`storage:manage`）

使用当前生效 S3 配置列出目标桶对象（最多统计 10 万），返回 `{ reachable, objects, message }`；未配置时 `reachable=false` 提示。

### `POST /api/admin/storage/sync`（`storage:manage`）

```json
{ "overwrite": false }
```

把本地 `images/`、`raw/` 下的对象按原 key 上传到目标桶，返回：

```json
{
  "scanned": 84, "uploaded": 84, "skipped": 0, "failed": 0,
  "bytesUploaded": 21800000, "failures": [], "elapsedMs": 3200
}
```

幂等：`overwrite=false` 时目标已存在且大小一致跳过；单文件失败不中断，明细最多 50 条。

### 迁移推荐流程（免费可选 Cloudflare R2）

| 配置项 | 示例 | 说明 |
|---|---|---|
| 管理端 S3 配置 / `WALLORA_S3_*` | `endpoint / region / bucket / accessKey / secretKey / pathStyle` | 在线保存即生效；环境变量作默认兜底 |
| `WALLORA_STORAGE_PROVIDER` | `local` / `s3` | 环境变量默认值；管理端切换后以数据库 `storage_settings.provider` 为准 |

1. 在「存储管理 → S3 兼容目标配置」填写并保存（无需重启）；
2. 「探测连接」确认桶可访问；
3. 「同步本地到 S3」，确认 `failed=0`；
4. 在「当前存储 → 存储模式」切到「S3 对象存储」（后端先探测再切换，即时生效）；新请求返回预签名直连，本地文件保留可随时切回 `local` 回滚。

**免费额度参考（2026-12）**：Cloudflare R2 永久免费 10GB 存储/月、100 万次 A 类操作、1000 万次 B 类操作，出站流量免费，S3 兼容；也可自建 MinIO。超出部分按量计费。

**注意**：切到 `s3` 后旧的本地 `/files/**` 链接失效（403），切回 `local` 后恢复；`s3_secret_key` 目前以数据库明文覆盖值保存（仅管理员可写、接口不回显），后续阶段计划改为加密存储。

## 应用发布（`/api/admin/releases`）

> 权限点 `releases:manage`（内置 admin 角色已授予）；详见 [ADR-010](../architecture/ADR-010-app-release-backend.md)。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/releases` | 版本列表（按 `versionCode` 倒序，含已发布与归档历史） |
| POST | `/api/admin/releases` | `multipart/form-data` 上传 APK 并登记版本 |
| POST | `/api/admin/releases/{id}/publish` | 发布指定版本（归档同渠道当前已发布版本） |
| POST | `/api/admin/releases/{id}/rollback` | 回滚到历史版本（等价于发布指定版本） |
| POST | `/api/admin/releases/{id}/unpublish` | 下线当前发布版本（仅当前已发布版本可下线） |

上传参数：`file`（APK 二进制）、`versionName`（如 `0.1.9`）、`versionCode`（正整数，必须严格大于同渠道历史最大值）、`notes`、`forceUpdate`（默认 `false`）、`minVersionCode`（默认 `0`）、`publish`（默认 `true`）、`channel`（默认 `default`）。服务端校验 APK ZIP 魔数、包体大小（默认 ≤ 512MB）与 SHA-256，字节经 `StorageService` 归档；若 `publish=true` 且同渠道已有发布版本，先归档旧版本再保存新版本，避免部分唯一索引 `uq_app_releases_published` 冲突。

公开清单与下载接口（无需登录；经 nginx 统一前缀访问时为 `/wallora/wallora-update/latest.json` 与 `/wallora/wallora-update/wallora-android.apk`，去前缀后命中下列后端路径）：

- `GET /wallora-update/latest.json`：平铺 JSON（与旧静态清单同构，无 `ApiResponse` 包装），字段 `platform / versionName / versionCode / apkUrl / downloadUrl / size / sha256 / notes / publishedAt / forceUpdate / minVersionCode`；无已发布版本返回 404。
- `GET /wallora-update/wallora-android.apk`：当前已发布版本 APK（`Cache-Control: no-store`）。
- `GET /api/v1/app/releases/latest`：`ApiResponse` 包装的同款清单。
- `GET /api/v1/app/releases/{id}/download`：指定历史版本 APK（不可变地址，`Cache-Control: public, max-age=86400, immutable`）。

错误码：`46200` 参数不合法（非 APK / 版本号格式 / 超限）、`46400` 版本不存在或未发布、`46900` 版本冲突（重复或降级 `versionCode`、下线非当前版本）。
