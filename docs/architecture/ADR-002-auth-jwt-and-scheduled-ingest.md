# ADR-002：无状态 JWT 鉴权与全局轮询式定时采集

- 状态：已采纳
- 日期：2026-12-15
- 相关章节：方案 5.1 / 6.2 / 7.10

## 背景

1. 管理端接口（图源、采集触发）此前无任何鉴权；流量入口需要能区分游客、登录用户与管理员。
2. 内容池需要持续增量供给，目前只能手工触发批次；定时任务必须幂等、可在失败后自愈，且不能因为某个图源异常拖垮整轮。
3. 项目希望少引第三方依赖（Boot 4 生态适配待验证），并在首版保持单机部署假设。

## 决策

### 认证

- **不引入完整 Spring Security 过滤链**，只引用 `spring-security-crypto` 的 BCrypt 原语；JWT 用 JDK `HmacSHA256` 自实现（`TokenService`），声明仅 `iss/sub/role/typ/iat/exp`。
- **无状态**：不存会话表；注销 = 账号软停用（`status=disabled`），refresh 立即失效，access 在短 TTL（默认 2h）内自然过期。
- **角色**：`guest` / `user` / `admin`；`JwtAuthFilter` 在 `/api/admin/**` 统一强制 admin（401/403 JSON），公开接口对缺失/失效令牌按匿名处理；CORS 预检放行。
- **引导管理员**用环境变量驱动，不提供默认口令、不自动提权已有普通账号。

### 定时采集

- 声明式图源以 `sync: {query, limit, enabled}` 显式 opt-in（YAML 与 `sources.config` 同构）；代码 Bean 默认不参与，可覆盖 `IngestAdapter.syncPolicy()`。
- 调度节拍用 Spring `@Scheduled(fixedDelay)` 全局单线程轮询，逐图源调用现有管道（`trigger=schedule`），失败只记日志并计数；幂等完全复用管道的 `(source, external_id)` 机制。
- 分布式锁、按源分频、游标增量暂不实现：首版单实例足够；`last_sync_at` 与 `sync` 块为后续扩展预留。

## 后果

- 正面：依赖少、启动快；鉴权与业务不耦合（模块只暴露 `AuthContext`/`TokenService`）；定时采集沿用同一管道，规则与手工触发一致。
- 代价：无法即时踢下线（需等待 access TTL）——后续需要时加 Redis 令牌版本号；调度在单实例内运行，多实例会重复触发——需改为分布式锁或外部 cron；`sync.query` 为静态检索词，关键词轮换需扩展策略字段。

## 未采纳的替代方案

- 完整 Spring Security：对当前两个角色和少量路径过重，且会引入过滤器链与序列化适配成本。
- 服务端 Session（Redis）：可即时撤销，但多一套会话存储与清理逻辑；首版单机、撤销容忍窗口可接受。
- Quartz / Spring Batch：适合复杂作业编排；当前只是「每 30 分钟把声明 sync 的图源各跑一批」，`@Scheduled` 足够。

## 修订（v1.4.20）

「未采纳完整 Spring Security」的结论已不再适用：应安全评审意见，已接入 **Spring Security 无状态过滤链**，
JWT 改由 **Nimbus JOSE+JWT** 签发校验，密码哈希升级为 **Argon2id**（BouncyCastle 实现，BCrypt 仅作遗留兼容）。
令牌无状态、无即时撤销、调度采用 `@Scheduled` 等其余取舍保持不变，详见 `ADR-005-standard-security-stack.md`。

