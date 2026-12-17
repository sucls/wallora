# ADR-008：管理端 RBAC 权限点、存储在线配置切换与采集任务流程

- 状态：已采纳
- 日期：2026-12-16

## 背景

- 管理端评审提出四类缺口：① 采集缺少「选图源 → 关键词取图 → 日志/结果图片」的完整任务流与结果图片可见性；② 用户/角色不能真正编辑，且接口权限仅按内置 `admin/user` 粗粒度判断；③ 存储管理只能看状态，S3 配置写死在环境变量、切换 provider 必须重启；④ 部分标签/图表相关能力与后续规划需要分期。
- 要求：能立即补齐的当前阶段落地；较大的增强按阶段写入方案规划，避免一次性引入过大改动。

## 决策

### 1. 采集任务与结果可见（`/ingest/batches` + ingest items）

- 管理端页面重组为四步流程：选择图源 → 输入关键词/可选归入分类 → 运行采集 → 查看结果与日志；运行成功自动打开采集结果抽屉。
- 抽屉上方为「采集到的图片」缩略图墙（`thumbnailUrl` 由当前存储提供方签名），下方为「处理日志」逐条状态表；日志表可按图源筛选并 10s 自动刷新。
- 后端 `IngestAdminService.ItemView` 增加 `title`、`imageId`、`imageKey`：通过 `sourceRepository` 取来源名 + `imageRepository.findBySourceAndExternalId` 关联入库图片，标题回退到归一化快照；`AdminIngestController` 将 `imageKey` 签名为 `thumbnailUrl` 返回。

### 2. RBAC：角色与权限点接口守卫

- Flyway V7：`sys_roles`（code/name/description/built_in/sort）与 `sys_role_permissions`（role_code, permission）；内置 `admin`（全部 13 个权限点）与 `user`（0 个权限点），内置角色不可删除且权限不可改。
- 权限点目录由 `PermissionCatalog` 代码维护（分组 + 中文名 + 描述），接口 `/api/admin/permissions` 动态返回；角色权限在 `RolePermissionService` 按角色实时查库（无缓存，权限修改即时生效）。
- 接口守卫：`@RequirePermission`（可标类/方法，多值为 any-of）+ `PermissionInterceptor`（仅拦截 `/api/admin/**`，方法优先于类；**未声明权限点的管理接口默认 403**）。`SecurityConfig` 将 `/api/admin/**` 从 `hasRole("ADMIN")` 调整为 `authenticated()`，认证仍由 JWT 过滤链负责，授权由拦截器按权限点裁决；缺权限返回 403 + 缺失权限点提示。
- 读接口支持多权限任一命中以支撑跨页面数据依赖（如图片库需要分类/标签列表、工作台需要图源/批次概览、采集任务需要图源列表）。
- 账号：`UserAdminService` 支持用户昵称/角色/状态编辑与角色 CRUD（编码格式、权限合法性、内置保护、被引用不可删、自锁与最后管理员保护）；`AuthService.MeView` 返回 `permissions`；前端登录落地页与路由/菜单按权限点动态过滤。
- 前端：`RequireAdmin` 以「至少一个权限点」作为管理端准入门槛；新增 `PermissionRoute` 页面级 403 与 `HomeRedirect` 首屏路由选择；`RolesPage` 重做为可编辑卡片 + 权限点分组勾选抽屉；`UsersPage` 动态角色选项 + 编辑抽屉。

### 3. 存储在线配置与运行时切换

- Flyway V8/V9：`storage_settings` 单行表（id=1）保存覆盖项：`provider`、`s3_endpoint/region/bucket/access_key/secret_key/path_style`；空字段回落到 `wallora.storage.*` 环境变量，兼容既有部署。
- storage 模块新增 `StorageRuntime`（合并 DB 覆盖 + env 默认值，维护版本号与快照）与 `StorageRouter`（`@Primary StorageService`，按生效 provider 委派 local/s3）；`LocalStorageService` 取消条件装配常驻；`S3StorageService` 取消条件装配，按配置版本号重建 `S3Client/S3Presigner` 并关闭旧客户端；`StorageSyncService` 改为读取 `StorageRuntime`。
- 管理端接口：`PUT /api/admin/storage/config` 保存配置（Access/Secret Key 留空保持原值，永不回显；Endpoint 须 http/https，Bucket 必填）；`POST /api/admin/storage/provider` 运行时切换，切 `s3` 前校验配置完整并探测桶连通性，不可达拒绝并保留原 provider；`GET /api/admin/storage` 新增 `accessKeyConfigured/secretKeyConfigured`；探测与同步接口复用同一套生效配置。
- 切换/保存无需重启；本地旧 `/files/**` 链接在 s3 模式失效、切回 local 恢复。

### 4. 分阶段计划与标签多值说明

- 评审第一点「标签应为多值」经核对：图片详情打标（`mode="tags"` 多值）、批量加/移除标签、标签受控词表、图源 `cms_tags` 数组、角色权限点、命名词库别名均为多值；本版未改其语义。
- 图表趋势图、多标签筛选、采集失败重跑、按钮级权限与审计日志、S3 密钥加密等列入方案文档新增的《管理端能力分阶段完善计划》P1/P2 阶段，避免当前阶段范围失控。

## 影响

- 新增 3 张表（`sys_roles`、`sys_role_permissions`、`storage_settings`，共 28 张）与 3 个迁移（V7/V8/V9，V9 修正 `storage_settings.id` 类型匹配 JPA 校验）；
- 管理端全部接口权限语义变化：仅 `admin` 有全部权限，自定义角色按勾选权限点访问；前端菜单与路由按 `/auth/me.permissions` 动态控制；
- storage 模块新增对 `wallora-common` 与 `spring-boot-starter-data-jpa` 依赖；
- 测试：账号/存储/管道/控制器测试同步更新，`mvn test` 269 项全绿；管理端 `npm run build`、`smoke:ui` 通过且控制台零错误；接口实测管理员 13 权限点、自定义角色增改删、guest 访问管理接口 403、匿名 401、存储配置校验与本地切换正常。
