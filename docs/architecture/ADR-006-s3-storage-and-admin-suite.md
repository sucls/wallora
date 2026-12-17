# ADR-006：S3 兼容对象存储扩展与管理端内容运营套件（图片库 / 标签 / 用户角色 / 存储迁移）

- 状态：已采纳
- 日期：2026-12-16

## 背景

- 评审要求补齐内容运营闭环：全状态图片检索与编辑、批量（含按图源）设置公开/私有、未打标/未分类图片的归类与打标（含智能推荐）、标签管理、用户与角色管理、分类页视觉重做；
- 上线后需要把本地磁盘原图平滑迁移到对象存储，切换后图片与下载链路自动生效；
- 之前 `StorageService` 只有 `LocalStorageService`，`provider` 注释里的 `oss` 尚未实现。

## 决策

### 1. 存储：新增 S3 兼容实现（`s3`），保留 `local`

- 引入 AWS SDK v2（`software.amazon.awssdk:s3` + `url-connection-client` 2.39.6），新增：
  - `S3Properties`（`wallora.storage.s3.*`，密钥仅环境变量）；`S3Clients` 统一构建 `S3Client` / `S3Presigner`；
  - `S3StorageService`（`@ConditionalOnProperty(provider=s3)`）：`put/signedUrl/downloadUrl/delete/exists`，`downloadUrl` 用 `response-content-disposition=attachment` 预签名，兼容 R2/MinIO（默认 path-style）与 OSS 的 S3 端点；
  - `StorageService` 增加默认方法 `downloadUrl(key, ttl)`（local 走 `signedUrl + download=1`）。
- `AdminStorageController` + `StorageSyncService`：概览统计只扫 `images/`、`raw/` 前缀（不包含 `seed/`），提供探测与幂等同步（大小一致跳过、可强制重传、逐条失败明细）。
- 迁移流程不改任何业务调用方：DB 只存 key，`/api/v1/images*` 现算地址。`provider` 从 `local` 切到 `s3` 并重启后，新响应自动换成预签名 URL；旧 `/files` 链接失效属于预期。

### 2. 管理端内容运营接口（content 模块）

- `AdminImageService` + `AdminImageController`：
  - 列表/统计：手写 native SQL 组合筛选（关键词、状态、可见性、来源、分类含子级、标签、无标签、未分类），`cms_tags` 批量取避免 N+1；
  - 编辑与批量统一走 `Image` 领域方法（新增 `editTitle` / `assignCategory` / `changeVisibility` / `resubmit`）：状态机与权利位闸门不可绕过；批量逐条容错并返回失败明细；按来源操作走同一筛选条件；
  - 规则标签建议：主色最近邻色名 + 中英文标题词典 + 分类风格映射，排除已有标签；不引入外部模型，后续可替换为 CLIP / 大模型；
  - native 时间列由 Hibernate 投影为 `Instant`，服务层统一转 UTC `OffsetDateTime`。
- `TagService` 扩展：管理端列表（全部图片计数）、增改删（同名校验、删除解除关联）、`attachManual`（origin=manual）与 `detach`。

### 3. 用户与角色（account 模块）

- `UserAdminService` + `AdminUserController`：用户查询/筛选、改角色与启停；保护：不能改自己、至少保留一个启用管理员；`User` 增加 `enable()` / `changeRole()`。
- 角色为内置 `admin` / `user` 两种（JWT 声明 + Spring Security 无状态链），`/api/admin/roles` 返回定义、权限清单与成员统计；暂不引入动态 RBAC 表。

### 4. 管理端 UI

- 菜单扩为 9 项：工作台；内容管理（图片库 / 分类管理 / 标签管理）；采集任务（图源管理 / 采集批次）；系统管理（用户管理 / 角色管理 / 存储管理）。
- 图片库：顶部 6 个可点统计卡 + 左侧分类筛选 + 右侧工具栏 / 批量栏 / 按日期分组复选网格 / 分页，点击卡片打开详情抽屉（大图、属性、标题/分类/可见性/状态操作、标签增删、智能推荐）；「按图源批量设置」弹窗。
- 滚动条：`.admin-content` 改为 `overflow: hidden`；各页使用 `.admin-page` 满高 flex 骨架；表格页用 `useTableScrollY` 测量容器高度设置 Table `scroll.y`，表格在内部滚动，页面不产生全局滚动；图片库网格在 `.images-scroll` 内滚动。
- 主题刷新：柔和灰底、白色卡片、14px 圆角、深蓝渐变侧栏、选中项品牌蓝渐变；分类管理改卡片式类目 + 子分类行；图源抽屉「配置 JSON」旁增加问号「配置说明」浮窗（按适配器类型列出字段与保存校验提示）。
- Vite 代理补充 `/files`，开发态图片正常加载。

## 影响

- 新增依赖：AWS SDK v2 S3（仅 storage 模块）；
- 兼容性：既有公开接口与收藏链路不变；`downloadUrl` 抽象化后 local/s3 行为一致；
- 文档：新增 `docs/api/admin-content.md`、`docs/api/admin-system.md`，更新 OpenAPI 契约（12 组新接口 + 生成前端类型）、README 与 admin-web README；
- 测试：新增 `AdminImageServiceTest`、`UserAdminServiceTest`、`StorageSyncServiceTest`、`S3StorageServiceTest`；全量 `mvn test` 通过；管理端 UI 冒烟覆盖新页面与滚动断言。
