# ADR-005：接入标准安全栈（Spring Security + Nimbus JOSE+JWT + Argon2id）

- 状态：已采纳（v1.4.20）
- 相关：`ADR-002-auth-jwt-and-scheduled-ingest.md`、`docs/api/auth.md`、`apps/server/src/main/java/com/cycads/app/wallora/web/SecurityConfig.java`

## 背景

v1.4.15 的首版鉴权刻意保持轻量：手写 HS256 JWT（Base64 + HMAC 拼装）、自写 `JwtAuthFilter` 拦截 `/api/admin/**`、
BCrypt 密码哈希。评审提出两点：①应使用 Spring Security / Sa-Token 这类成熟框架而不是自写安全逻辑；
②JWT、密码哈希与加密原语应使用标准库（如 `nimbus-jose-jwt`、BouncyCastle）。

## 决策

1. **Spring Security 无状态过滤链**（`apps/server`）：`spring-boot-starter-security` 统一做授权与异常响应；
   `JwtAuthFilter` 只负责认证（解析 Bearer access token → 写入 `SecurityContext` 与 `AuthContext`），
   `/api/admin/**` 要求 `ROLE_ADMIN`；未认证 401、角色不足 403，响应体沿用统一 `{code,message,data}` 结构。
   关闭 CSRF / formLogin / httpBasic / logout，会话策略 `STATELESS`；排除默认内存用户自动配置。
2. **Nimbus JOSE+JWT**（`wallora-account`）：`TokenService` 用 `SignedJWT` + `MACSigner`/`MACVerifier`（HS256）
   签发与校验，保留 `iss/sub/role/typ/iat/exp` 声明结构；显式校验 `alg` 防算法混淆。
   密钥 ≥32 字节时直接使用（与既签发的生产令牌兼容）；不足 32 字节（仅本地占位值）按 SHA-256 派生。
3. **Argon2id 密码哈希**：使用 `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`（Spring Security Crypto
   封装 + BouncyCastle 的 Argon2 实现）。**使用 `bcprov-jdk18on` 而非 `bcprov-jdk15on`**：后者是旧维护线，
   `jdk18on` 是当前维护的 JDK 8+ 构件，内容等价且与 Spring Security 7 对齐。
   新密码一律 Argon2id；存量 BCrypt 哈希继续可校验，登录成功后自动重哈希升级；Flyway V4 把 `users.password_hash`
   放宽到 `varchar(255)`。
4. **CORS**：`WebConfig` 只暴露一个 `CorsConfigurationSource` Bean，Spring Security 的 CORS 过滤器与 MVC 共用，
   避免两套来源配置重复写响应头。

## 为什么不选 Sa-Token

Sa-Token 在「登录态、踢人下线、注解鉴权、多端登录」等以服务端会话为中心的场景确实更简洁，中文文档友好；
但本项目的鉴权形态是**面向 SPA / 移动端的无状态 Bearer JWT**（access 2h + refresh 30d），不需要 HttpSession
或服务端在线表。Sa-Token 的默认能力依赖服务端会话存储（内存/Redis），要落到纯 JWT 仍需额外接入
`sa-token-jwt` 并自行适配 `Authorization` 头与刷新逻辑；同时会与 Spring Security 生态（如 Actuator 安全、
测试支持）脱节。已完成的 Spring Security 无状态链与现有代码/测试/前端契约无缝衔接，故保持当前选型。
若后续引入「强制下线 / 多端互踢 / 权限注解」，可再评估把无状态令牌升级为 Redis 会话表或接入 Sa-Token。

## 后果

- 正面：授权规则集中在 `SecurityConfig`，认证与授权分离；JWT 与密码哈希均由成熟库实现，避免自写密码学；
  响应格式与前端 `ApiError` 兼容（401 `40100` / 403 `40300` 不变）。
- 代价：本地占位密钥（<32 字节）派生了新的签名密钥，升级前用开发占位值签发的旧令牌会失效，重新登录即可；
  生产密钥 ≥32 字节不受影响。Spring Security 增加启动时间约数百毫秒，属可接受范围。
- 测试：`JwtAuthFilterTest` 聚焦认证上下文写入；真实库冒烟 `LiveAuthTest` 增加 401/403/200 链路与
  BCrypt→Argon2id 自动升级校验（`WALLORA_LIVE=true` 执行）。
