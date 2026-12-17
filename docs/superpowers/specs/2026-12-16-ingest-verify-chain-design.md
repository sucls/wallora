# 入库校验组件链（ingest verify chain）设计

- 日期：2026-12-16
- 状态：待评审
- 相关代码：`IngestPipeline#verify`（modules/wallora-pipeline）、`IngestProperties`（wallora.ingest.*）、图源/采集管理端

## 意图与为什么

采集导入时 `IngestPipeline#verify` 把 4 个校验硬编码串在一起，任一不过即拒绝入库。目前批量出现
「分辨率不足： 长边 960 < 1200」「比例不符： h/w=0.56 < 0.85」两类失败，运营想放宽或关闭某些校验时
只能改 yml 并重启。目标：把 verify 拆成**可独立启停、可配参数的检查组件链**，管理端提供全局配置页
（组件名称 / 组件描述 / 开关 / 参数），库内配置覆盖 yml 默认值、保存即生效。

门槛的业务依据（方案 3.3 第 9–10 条）不变：长边 ≥1200 是为 1080p 派生留余量；h/w ≥0.85 是因为手机
壁纸画布 9:19.5，横图只能大裁切或模糊填充。拆链是让运营**可调**，不是让标准消失。

## 目标

- verify 拆为组件链；每个组件：key、名称、描述、是否启用、参数（带类型与范围）。
- 管理端新增「校验组件」页：列表展示全部组件，行内开关即时保存，参数弹窗编辑。
- 配置优先级：库内表 `ingest_check_configs` > yml（`wallora.ingest.*`，作默认值兜底）。
- 采集任务页（/ingest/batches）布局优化：发起采集表单置顶并占满一行；统计卡片对齐工作台样式。
- 保存前校验参数（类型、范围、必填），非法不落库；保存后即时生效，无需重启。
- 拒绝行为不变：任一启用组件不通过 → 该条 FAILED，原因写入 `last_error`（文案风格沿用现状）。

## 非目标

- 按图源差异化配置（用户已选全局一套；未来若需要，在组件配置上加 source 维度即可，表结构预留 jsonb 参数已够用，但不实现）。
- WARN 模式（ soft 告警仍入库）：v1 只有拒绝一种行为。
- 历史批次按新规则重放（raw_key/normalized 已留档，属后续独立功能）。
- 派生管线、阈值推荐值计算。

## 反目标

- 不允许通过关闭组件绕过 `Image.create` 的领域前置条件：`rights_flags` 非空、宽高为正
  （`Image.java` 会抛 IllegalArgumentException，关了组件照样失败，只是报错更晚更模糊）。
  因此这两个组件标记为 mandatory，UI 开关置灰。

## 约束

- 模块边界：校验链放 `modules/wallora-pipeline`（校验是管道职责；`wallora-ingest` 只产出
  NormalizedItem/FetchedAsset，不动）。ArchUnit `ModuleBoundaryTest` 必须继续通过。
- DB 迁移：现有 V1–V10，新增 `V11__ingest_check_configs.sql`（Flyway，PostgreSQL）。
- 权限：沿用 `@RequirePermission`；新增权限点 `ingest:checks-manage`（PermissionCatalog 代码内置，
  归在现有「采集任务」权限组下），V11 中种子给 admin 角色（insert ... on conflict do nothing，
  仿 V10__home_hero_slots.sql 先例）。
- 前端惯例：React + antd + react-query，与图源管理页同构；admin-web 无前端测试惯例，不新增。

## 方案（Approaches）

| 方案 | 说明 | 取舍 |
|---|---|---|
| A. 全局一套（选中） | 新表存全局组件配置，所有图源共用 | 最贴近截图页面形态；质量标准是产品级的；实现最小 |
| B. 按图源 config 加 checks 块 | 配置分散在各图源抽屉 | 灵活但 UI/校验复杂度翻倍，当前没有按源差异化的诉求 |
| C. 全局默认 + 图源覆盖 | 两层合并 | 灵活度最高，但要维护合并语义与两层 UI，过度设计 |

用户已确认选 A。

## 组件清单（v1）

| key | 名称 | 描述 | 参数 | 默认 | 可关闭 |
|---|---|---|---|---|---|
| rights-present | 权利位检查 | 缺少权利位时无法判断能否分发，拒绝入库 | 无 | 启用 | 否（mandatory） |
| dimensions-valid | 尺寸合法性 | 宽高必须为正数，否则无法落库与派生 | 无 | 启用 | 否（mandatory） |
| min-long-side | 最小长边 | 长边低于阈值拒绝入库；1080p 派生建议 ≥1200 | `min-long-side`: int ≥1 | 1200（取 yml） | 是 |
| min-aspect-ratio | 最小高宽比 | h/w 低于阈值拒绝；手机竖版画布建议 ≥0.85 | `min-aspect-ratio`: double >0 | 0.85（取 yml） | 是 |
| file-size | 文件大小 | 字节数超出 [min, max] 拒绝；防无效小图/超大原图撑存储 | `min-bytes`: long ≥0（默认 0=不限）；`max-bytes`: long ≥1（默认 20971520 = 20MB） | 启用 | 是 |

- 组件元数据（key、名称、描述、参数定义 name/type/required/min/max/default）在代码中声明，
  随 GET 接口下发，前端按参数定义渲染表单，不写死。
- **默认值三层**：所有组件的 enabled/params 默认值先声明在 `@ConfigurationProperties`
  （`IngestProperties`，代码内写死缺省值）→ yml 可覆盖 → 库内 `ingest_check_configs`
  行覆盖最优先。即「库里没配置走 yml，yml 没写走 properties 默认值」。
- file-size 的判定数据来自 `FetchedAsset.bytes().length`，校验上下文需把 asset 一并传入
  （现状 verify 只看 NormalizedItem）。

## 存储

```sql
create table ingest_check_configs (
    check_key  varchar(64) primary key,          -- 组件 key，对应代码注册表
    enabled    boolean     not null,
    params     jsonb       not null default '{}'::jsonb,
    updated_at timestamptz not null default now()
);
```

- 一行一个组件；查不到行 → 该组件用内置默认（enabled=默认、params=默认）。
- 管道每次 `run` 开始时查一次全表（每批次一次，不做缓存；量小、且保存即生效比省一次查询重要）。

## 运行时行为

- 新增 `pipeline/service/checks` 包：
  - `CheckContext`：{ NormalizedItem, FetchedAsset }。
  - `IngestCheck` 接口：`String check(CheckContext ctx, Map<String,Object> params)`，返回 null=通过，否则=拒绝原因。
  - 每个组件一个实现类，附带 `CheckDefinition` 元数据（key/name/description/参数定义/默认启用/mandatory）。
  - `IngestCheckRegistry`：Spring 注入全部组件，按声明顺序排列；`evaluate(ctx, configs)` 返回第一个拒绝原因。
- `IngestPipeline.ingest()`：`verify(normalized)` 改为 `checks.evaluate(new CheckContext(normalized, asset))`；
  非 null → `item.fail(reason)`，其余流程不动。
- 拒绝文案沿用现状格式，如「分辨率不足： 长边 960 < 1200」「比例不符: h/w=0.56 < 0.85」。

## 管理端 API（docs/api/admin-ingest.md 同步更新）

- `GET /api/admin/ingest/checks` → `[{ key, name, description, mandatory, enabled, params, defaults }]`；
  enabled/params 为生效值（库内覆盖后），defaults 为 yml/内置默认。
- `PUT /api/admin/ingest/checks/{key}`，body `{ enabled?, params? }`：**null 表示保持不变**
  （仿 `SourceAdminService.UpdateSource` 惯例）。`params` 一旦提供即整体替换：必须是该组件
  全部定义参数的完整合法集合（逐个做类型/范围/必填校验，不过 → 400 不落库）；这样 API 路径上
  不会出现「行存在但参数缺键」的中间态。只传 `{enabled}`（行内开关场景）不触发参数校验。
  mandatory 组件传 enabled=false → 400。保存后立即生效（管道下次 run 即读新值）。
- 新控制器 `AdminIngestCheckController`（apps/server/api/ingest 包），权限 `ingest:checks-manage`。
- contracts/openapi.yaml 增补两个端点。

## 管理端 UI

- 新页面 `apps/admin-web/src/pages/ingest/ChecksPage.tsx`，路由 `/ingest/checks`，挂在「采集中心」菜单组
  （AdminLayout 的 MENU_DEFS/ROUTE_META + PermissionRoute 的 ORDERED_ROUTES + App.tsx 三处登记，
  权限 `ingest:checks-manage`）。
- 页面形态**按参考截图做视觉还原**：通栏表格三列——组件名称（加粗）/ 组件描述（灰字）/
  组件状态（右侧 Switch + 「启用/停用」文字），浅色描边行、灰色表头，无多余卡片包裹。
- 参数入口：有参数的组件在状态列左侧加「参数」文字链（不破坏截图三列主体观感），点开 Modal
  按参数定义渲染表单；mandatory 组件 Switch 置灰禁点并 tooltip 说明。
- 开关与参数保存成功后 toast 提示。
- 服务层 `services/ingestChecks.ts`；组件元数据类型进 api-types（由 openapi 生成则重新生成）。

### 采集任务页布局优化（同一改动带上的 UI 优化）

现状问题：发起采集表单（`layout="inline"`）塞在页面中下部的卡片里，上方还压着四步流程提示条；
统计卡片比工作台同款少提示行。

目标布局（自上而下）：
1. PageHeader 不动。
2. 「发起采集任务」卡片置顶：图源（定宽选择器）+ 关键词（输入框弹性撑满剩余宽度）+ 归入分类
   （定宽）+ 最多处理（定宽 InputNumber）+ 运行采集按钮，单行铺满。
3. 统计卡片对齐工作台 `StatCards` 样式：大数字 + 单位 + 提示行 + 彩色图标。四张卡不变
   （采集日志/累计发现/累计入库/失败条目），提示行示例：采集日志显示「进行中 n 批」、
   累计入库显示「共发现 n 张」、失败条目在 >0 时显示「点击查看失败原因」。
4. 采集日志表格不动（含 10s 自动刷新）。
5. 删除 `.ingest-steps` 四步流程提示条（表单置顶后信息重复）；global.css 中该样式一并清理。

改动文件：`BatchesPage.tsx`（结构重排 + 提示行数据）与 `global.css`（run-form 整行布局、stat 卡片
复用现有类名则只删 dead 样式）。

## 测试

- 后端单测：每个组件的通过/拒绝/边界（含 file-size 上下限）；配置解析（库内覆盖 yml 兜底、缺行用默认）；
  registry 顺序与「第一个拒绝原因」；mandatory 组件拒绝 enabled=false 的保存。
- `IngestPipelineTest` 更新：默认配置下行为与拆链前等价（同阈值同文案）。
- 控制器测试仿 `AdminControllersTest` 风格（400 分支）；注意 standalone MockMvc 不注册
  `PermissionInterceptor`，权限用例改用注解断言（或把拦截器接进 standalone setup），
  避免「仿风格」导致权限根本没被测到。
- Flyway：迁移在真实库/测试库可应用（项目现有 LiveIngestPipelineTest 冒烟惯例）。

## 影响面

- modules/wallora-pipeline：新增 `service/checks` 包；`IngestPipeline` 改 verify 调用；`IngestProperties` 保留。
- apps/server：`V11__ingest_check_configs.sql`（建表 + admin 权限种子）、`AdminIngestCheckController`、
  PermissionCatalog 加权限点。
- apps/admin-web：ChecksPage、菜单、路由、PermissionRoute 清单、services/ingestChecks.ts、api-types；
  BatchesPage 布局重排 + global.css 清理。
- 文档：docs/api/admin-ingest.md、contracts/openapi.yaml。

## 留给构建者的决定（minor）

- 参数编辑用 Modal 还是可展开行（倾向 Modal，与站点内其它编辑交互一致）。
- GET 列表是否附带 updatedAt（倾向附带，便于排查「保存是否生效」）。
- file-size 的 max-bytes 默认 20MB 是否合理（按存储与典型原图体量定，实现时可再调）。
