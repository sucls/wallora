# ADR-011：个人访问凭证（Personal Access Token）

- 状态：已采纳（2026-12-23）
- 关联：ADR-002（JWT 鉴权）、ADR-008（RBAC 权限点）、ADR-009（Chrome 扩展推送）、ADR-010（应用发布后台化）；Flyway V29 / V30

## 背景

1. Chrome 图片采集扩展与 APK 发布脚本此前直接使用管理员登录后的 JWT accessToken（默认 24 小时过期）或管理员账号密码：扩展需要频繁粘贴新 token，脚本需要暴露密码或手工换取临时 JWT。
2. 缺少按用途隔离权限的手段：一个能登录管理端的 token 可调用全部管理接口，且无法单独吊销。
3. 需要类似 GitHub Personal Access Token 的凭证管理：备注、过期时间、权限范围、只显示一次明文、随时吊销、可查看最近使用。

## 决策

- 新增表 `sys_access_tokens`（V29；V30 将 `token_hash` 调整为 `varchar(64)` 与 JPA 校验一致）：`user_id / name / token_prefix / token_hash(unique) / scopes(jsonb) / expires_at / last_used_at / revoked_at / created_at`；只保存 SHA-256 哈希与展示前缀，明文只在生成响应中返回一次。
- 凭证格式 `wlr_pat_<32字节随机 Base64URL>`；通过现有 `Authorization: Bearer <凭证>` 发送，不改变扩展与发布脚本的接口协议。
- 权限范围（scopes）复用 `PermissionCatalog` 权限点 key，必须为当前账号角色权限的子集；认证时再与账号当前角色权限取交集，权限回收/账号停用立即生效。
- `AuthPrincipal` 增加 `scopes` 与 `tokenId`（普通 JWT / 游客为 null，保持兼容）；`PermissionInterceptor` 在角色权限判断基础上校验 `principal.allowsPermission`。
- `JwtAuthFilter` 按 `wlr_pat_` 前缀分流到 `AccessTokenService.authenticate`，其余令牌仍按原 JWT 逻辑解析；吊销/过期/无效凭证按匿名处理（受保护接口 401）。
- 管理接口 `/api/v1/auth/access-tokens`（列表、可授予 scopes、生成、吊销）仅允许当前账号的登录会话（JWT）调用，PAT 自身不可管理凭证；只能查看/吊销自己的凭证。
- 管理端新增「系统管理 → 访问凭证」页面（GitHub Classic PAT 风格）：备注、有效期（7/30/90/365 天或永不过期，默认 90 天）、按角色权限分组的 scopes 勾选与「Chrome 扩展推送（ingest:run）」「APK 发布脚本（releases:manage）」快捷预设；生成后弹窗仅展示一次完整凭证；列表展示前缀、权限、过期/最近使用/状态并可吊销。
- Chrome 扩展设置项改为「访问凭证」提示；`tools/publish-mobile-update.mjs` 的 `--token` / `WALLORA_ADMIN_TOKEN` 支持直接填写 PAT；原登录 JWT 与账号密码登录流程保持不变。

## 取舍

- 不做 GitHub 式细粒度资源级权限、组织授权与凭证编辑；权限粒度到管理端权限点即可满足扩展/发布脚本场景。
- 不引入凭证缓存：每次请求按哈希查库，吊销即时生效；现有流量很小，后续如有性能需要可加短 TTL 缓存与主动失效。
- `last_used_at` 做 1 分钟节流更新，避免每个请求都写库。
- 每账号同时有效的凭证最多 50 个（已过期/已吊销不计入，提示先吊销不用的凭证）；过期/吊销记录保留用于展示与审计，不自动物理删除。

## 影响

- 新增 Flyway V29 / V30、`wallora-account` 的 `AccessToken` / `AccessTokenRepository` / `AccessTokenService`、`AccessTokenController`、管理端访问凭证页与路由菜单；
- `JwtAuthFilter`、`SecurityConfig`、`AuthPrincipal`、`PermissionInterceptor`、`AuthService.me` 调整以支持 scoped PAT；
- 扩展与发布脚本无需改请求协议；旧管理员 JWT 登录继续有效。
