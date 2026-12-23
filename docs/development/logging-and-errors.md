# 日志与异常规范

本文说明服务端日志（级别 / 格式 / 请求链路 / trace 排查）与异常体系（错误码 / 模块异常工具类 / 全局处理）。

## 1. 日志

### 1.1 配置与级别

- 配置位于 `apps/server/src/main/resources/application.yml` 与 `logback-spring.xml`。
- 业务包 `com.cycads.app.wallora` 默认 `INFO`，由环境变量 `WALLORA_LOG_LEVEL` 控制：

```bash
# 平时（默认 INFO）
java -jar apps/server/target/wallora-server.jar

# 排查问题：打开请求链路、查询条件、采集与存储的 trace 日志
WALLORA_LOG_LEVEL=TRACE java -jar apps/server/target/wallora-server.jar
```

Windows 终端可在启动前设置用户/当前会话环境变量 `WALLORA_LOG_LEVEL=TRACE`（服务端读取进程环境变量）。
只需看某类问题时也可以设 `WALLORA_LOG_LEVEL=DEBUG`；Spring Boot 仍支持按包名单独调级（如 `LOGGING_LEVEL_COM_CYCADSD_...`）。

### 1.2 输出格式与链路串联

```
%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [req=%X{requestId:-}] [uid=%X{userId:-}] [%thread] %logger{36} - %msg%n
```

- `req`：请求 ID。`RequestIdFilter` 优先沿用上游 `X-Request-Id`（8–64 位字母数字/短横线），否则生成 UUID；
  写入 MDC 并回写响应头 `X-Request-Id`，客户端 / nginx / 后端用同一 ID 串起整条调用链。
- `uid`：已认证用户 ID（游客为 `guest`，匿名请求为空），由 `JwtAuthFilter` 写入 MDC，请求结束清理。
- 请求开始/结束（方法、URI、状态码、耗时）在 `TRACE` 级别打印；耗时 ≥ 2000ms 的请求（健康检查除外）在 `WARN` 级别记录「慢请求」。

### 1.3 各层日志约定

| 层级 | 位置 | 级别与内容 |
|---|---|---|
| 请求链路 | `RequestIdFilter` / `JwtAuthFilter` / `PermissionInterceptor` | `TRACE` 请求起止与耗时、令牌认证通过、权限校验通过；`DEBUG` 无效令牌按匿名处理；`WARN` 权限校验失败、管理接口缺少身份/权限注解、慢请求 |
| 全局异常 | `GlobalExceptionHandler` | 业务异常 4xx → `WARN`（5xx → `ERROR` + 堆栈）；参数校验失败 / 非法参数 → `WARN`；未预期异常 → `ERROR` + 堆栈；异常堆栈细节在 `TRACE` |
| 账号 | `AuthService` / `TokenService` / `UserAdminService` | `INFO` 注册、登录成功、刷新、注销、后台新增/修改用户与角色；`WARN` 登录失败；`TRACE` 游客访问、令牌签发/校验、`/auth/me`、列表查询 |
| 内容 | `AdminImageService` / `CategoryService` / `TagService` / `HomeHeroService` / `FavoriteService` / `TitleLexiconService` / `TitleSuggestionService` | `INFO` 图片更新/批量操作/删除、分类/标签/首屏精选/词库主题与词条变更；`WARN` 批量失败项、标题生成失败/提供方回退；`TRACE` 公开查询条件与结果数、详情查询、收藏、标签写入、词库预览 |
| 采集管道 | `IngestPipeline` / `IngestTaskService` / `IngestAdminService` / `IngestScheduler` / `PushIngestService` | `INFO` 批次完成、入库成功、任务创建/修改/删除/执行、Push 入队与处理；`WARN` 入库校验拒绝、条目失败、原始响应留档失败、任务执行失败；`TRACE` 开始采集、候选发现、定时无新增跳过、重复候选跳过、任务执行结果 |
| 采集适配器 | `DeclarativeApiAdapter` / `DirectoryAdapter` / `SiteAdapter` | `TRACE` 发现开始/完成、列表响应状态与字节数、目录扫描文件数与候选数、文件读取；`DEBUG` 清单加载；`WARN/ERROR` 清单解析失败、目录文件读取失败 |
| 存储 | `LocalStorageService` / `S3StorageService` / `StorageRouter` / `StorageRuntime` / `StorageSyncService` | `INFO` S3 配置保存、提供方切换、同步开始/完成；`WARN` 非法 key、同步失败项；`ERROR` 本地读写失败；`TRACE` 路由与读写 key/字节数；`DEBUG` S3 客户端重建、配置刷新 |
| 配额 | `FreeTierEntitlementService` | `TRACE` 权益判定 |

**脱敏约束**：不打印密码、令牌、签名 URL、Access/Secret Key、请求体原文；搜索关键字/账号仅记录是否存在或类型，不记录明文邮箱与手机号。

## 2. 异常体系与错误码

### 2.1 错误码分段（`ErrorCode`）

新增模块参数错误码统一为 `4xxxx`（HTTP 400），既有错误码值不变（只追加不复用）：

| 分域 | 值 | 说明 |
|---|---|---|
| 通用 | `40000` / `40100` / `40300` / `40400` / `50000` | 参数不合法 / 未登录 / 无权 / 资源不存在 / 服务异常 |
| 配额 `41xxx` | `41001` / `41002` | 今日下载额度已用完（429）/ 今日投稿额度已用完（429，UGC） |
| 内容 `42xxx` | `42001` / `42002` / `42200` / `42201` | 分辨率不可用 / 内容未上架 / 内容参数不合法 / 投稿状态冲突或重复上传（409，UGC） |
| 采集 `43xxx` | `43001` / `43002` / `43200` | 图源停用（409）/ 采集失败（502）/ 采集参数或配置不合法（新增） |
| 账号 `44xxx` | `44200` | 账号参数不合法（新增） |
| 存储 `45xxx` | `45200` / `45201` | 存储参数不合法（新增）/ 存储读写失败（新增，500） |
| 应用发布 `46xxx` | `46200` / `46400` / `46900` | 发布参数不合法（400）/ 版本不存在（404）/ 版本冲突（409，ADR-010） |

每个 `ErrorCode` 绑定 HTTP 状态码，`GlobalExceptionHandler` 据此返回，不在控制器里硬编码状态。

### 2.2 模块异常工具类

每个模块提供 `error` 包下的静态工厂（返回带错误码的 `BusinessException`）：

| 模块 | 工具类 | 常用方法 |
|---|---|---|
| 公共 | `com.cycads.app.wallora.common.error.CommonException` | `badRequest` / `unauthorized` / `forbidden` / `notFound` / `internal` |
| 账号 | `com.cycads.app.wallora.account.error.AccountException` | `illegalArgument`(44200) / `badRequest` / `unauthorized` / `notFound` |
| 内容 | `com.cycads.app.wallora.content.error.ContentException` | `illegalArgument`(42200) / `badRequest` / `notFound` / `notPublished` / `internal` |
| 采集 | `com.cycads.app.wallora.ingest.error.IngestException` | `illegalArgument`(43200) / `badRequest` |
| 采集编排 | `com.cycads.app.wallora.pipeline.error.PipelineException` | `illegalArgument`(43200) / `badRequest` / `notFound` / `sourceDisabled` / `adapterFailed` / `internal` |
| 存储 | `com.cycads.app.wallora.storage.error.StorageException` | `illegalArgument`(45200) / `badRequest` / `internal` |
| 配额 | `com.cycads.app.wallora.quota.error.QuotaException` | `quotaExceeded` / `variantUnavailable` |

公共格式化/构造逻辑在 `ErrorFactory`。用法：

```java
// 推荐写法 1：消息 + 参数（没有 {} 时自动拼成「消息: 参数」；有 {} 时按占位符替换）
throw IngestException.illegalArgument("分页游标非法（应为页码/偏移量）", cursor);
throw ContentException.illegalArgument("图片宽度非法: {}", width);

// 推荐写法 2：保留底层 cause（不参与消息格式化）
throw IngestException.illegalArgument("manifest.json 解析失败（应为条目数组）: " + e.getMessage(), e);

// 常用语义
throw AccountException.unauthorized("账号或密码错误");
throw ContentException.notFound("图片不存在", id);
throw PipelineException.sourceDisabled("图源已停用", sourceKey);
throw StorageException.badRequest("存储提供方仅支持 local / s3: " + provider);
```

`GlobalExceptionHandler` 的兜底规则：
- `BusinessException` → 按 `ErrorCode.httpStatus()` 返回，`code = ErrorCode.code()`；
- `IllegalArgumentException`（未迁移的旧代码或底层 JDK 抛出）→ 400 + 通用 `BAD_REQUEST`，细节只进日志；
- 参数校验（`MethodArgumentNotValidException` / `ConstraintViolationException`）→ 400；
- 其余异常 → 500 + 通用 `INTERNAL`，堆栈只进 `ERROR` 日志。

> 迁移记录：原 `throw new IllegalArgumentException(...)`（29 个文件 / 96 处）已全部改为对应模块的 `illegalArgument(...)`；
> 原 `new BusinessException(...)` 已改为模块异常工厂（原有错误码与提示文本保持不变）。`wallora-ingest` / `wallora-quota`
> 因新增模块异常类补充了 `wallora-common` 依赖（仍满足模块单向依赖约束）。
