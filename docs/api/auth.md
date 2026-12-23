# 账号与认证接口（`/api/v1/auth`）

> 统一响应外壳 `{ "code": 0, "message": "ok", "data": ... }`；错误时 HTTP 状态随错误码映射（400/401/404）。
> 令牌放在请求头：`Authorization: Bearer <accessToken>`。字段命名与实现见方案 7.10。

## 角色与令牌

| 角色 | 来源 | 有效期 | 说明 |
|---|---|---|---|
| `guest` | `POST /api/v1/auth/guest` | 7 天（无 refresh） | 匿名浏览；带 `deviceFp`，作为游客配额计数主体 |
| `user` | 注册 / 登录 | access 2h + refresh 30d | 普通注册用户 |
| `admin` | 引导管理员创建 | access 2h + refresh 30d | 才能访问 `/api/admin/**` |

- `accessToken` 过期后：客户端用 `refreshToken` 调 `/refresh` 换新的一对；公开接口在无令牌/过期时按匿名处理，不会阻断浏览。
- 首版未接入短信/邮件通道：手机号、邮箱只做格式与唯一性校验，未验证可达性。
- 首个管理员：部署时设置 `WALLORA_ADMIN_EMAIL` 与 `WALLORA_ADMIN_PASSWORD`（≥8 位），首次启动且该邮箱未注册时创建；未设置则不创建任何管理员，管理端接口保持不可用。

## 接口

### `POST /api/v1/auth/guest` — 游客登记 / 续期

```json
{ "deviceFp": "a1b2c3d4e5f6a7b8c9d0" }
```

- `deviceFp` 由客户端生成，16–64 位字母、数字、`_`、`-`；格式不合法返回 400。
- 设备首次出现则插入 `sys_devices`，已存在则刷新 `last_ip` / `last_active_at`。

响应 `data`：

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIs...",
  "tokenType": "Bearer",
  "expiresIn": 604800,
  "role": "guest",
  "deviceFp": "a1b2c3d4e5f6a7b8c9d0"
}
```

### `POST /api/v1/auth/register` — 注册并登录

```json
{ "email": "ada@example.com", "phone": null, "password": "your-password", "nickname": "Ada" }
```

- 邮箱与手机号至少填一个；密码 8–64 位（**Argon2id** 存储；存量 BCrypt 哈希仍可登录，登录成功后自动升级为 Argon2id）；昵称可省略（默认取邮箱前缀或手机号后四位）。
- 重复邮箱/手机号返回 400；成功返回与登录相同的令牌结构（含 `refreshToken`、`userId`、`role`）。

### `POST /api/v1/auth/login` — 登录

```json
{ "account": "ada@example.com", "password": "your-password" }
```

`account` 可传邮箱或手机号；失败统一返回 401 `code=40100`「账号或密码错误」。

### `POST /api/v1/auth/refresh` — 刷新令牌

```json
{ "refreshToken": "eyJhbGciOiJIUzI1NiIs..." }
```

仅接受 `typ=refresh` 的令牌且账号仍为 `active`；返回新的 access + refresh。access token 传到这里会被拒绝。

### `GET /api/v1/auth/me` — 当前身份

需携带有效令牌（游客也可调用）：

```json
{ "role": "user", "userId": 5, "deviceFp": null, "email": "ada@example.com", "phone": null, "nickname": "Ada" }
```

无令牌或令牌失效返回 401。

### `POST /api/v1/auth/deactivate` — 注销账号

需登录账号（游客令牌返回 401「需要登录账号」）。将账号置为 `disabled`：保留数据用于审计，`refresh` 立即失效，已签发 access 最迟在有效期后失效；登录返回 401。

### 个人访问凭证（Personal Access Token，ADR-011）

用于 Chrome 图片采集扩展、APK 发布脚本等长期/按用途访问，替代管理员登录 JWT（24h）或账号密码。

- 凭证格式：`wlr_pat_` + 43 位 Base64URL；通过 `Authorization: Bearer <凭证>` 携带，与 JWT 使用同一请求头；
- 权限范围（`scopes`）为管理端权限点 key 的子集，认证时与账号当前角色权限取交集；权限被回收、账号停用或凭证过期/吊销后立即失效；
- 明文只在生成响应中返回一次，列表仅返回前缀（如 `wlr_pat_ab12cd…wxyz`）；当前每账号最多 50 个凭证；
- 以下接口仅允许管理员登录会话（JWT）调用，不接受 PAT 自身调用；游客返回 401：

| 方法与路径 | 说明 |
|---|---|
| `GET /api/v1/auth/access-tokens` | 当前账号的凭证列表（备注、前缀、scopes、创建/过期/最近使用时间、状态 `active/expired/revoked`） |
| `GET /api/v1/auth/access-tokens/scopes` | 当前账号可授予的权限范围（权限点目录 `key/group/label/description`） |
| `POST /api/v1/auth/access-tokens` | 生成凭证：`{ "name": "Chrome 扩展推送", "scopes": ["ingest:run"], "expiresInDays": 90 }`；`expiresInDays=0` 表示永不过期，缺省 90 天，最大 3650 天；响应 `plainToken` 仅此一次返回 |
| `DELETE /api/v1/auth/access-tokens/{id}` | 吊销自己的凭证（立即生效，幂等） |

常用组合：Chrome 扩展推送只需 `ingest:run`；APK 发布脚本只需 `releases:manage`。管理端「系统管理 → 访问凭证」提供按权限点分组勾选与两个快捷预设。

## curl 示例

```bash
# 游客
curl -s -X POST http://localhost:17080/api/v1/auth/guest \
  -H 'Content-Type: application/json' -d '{"deviceFp":"a1b2c3d4e5f6a7b8c9d0"}'

# 管理员登录（需先通过 WALLORA_ADMIN_EMAIL / WALLORA_ADMIN_PASSWORD 创建）
TOKEN=$(curl -s -X POST http://localhost:17080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"account":"admin@example.com","password":"your-admin-password"}' \
  | python -c 'import sys,json;print(json.load(sys.stdin)["data"]["accessToken"])')

# 管理端接口需管理员令牌
curl -s http://localhost:17080/api/admin/sources -H "Authorization: Bearer $TOKEN"
```
