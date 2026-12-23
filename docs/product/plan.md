# 壁纸图片应用 · 产品与开发方案（v1.4.49）

> 版本 v1.4.49 · 2026-12-22  
> 范围：管理端（Web）、PC 用户端（Web）、安卓应用端、服务端  
> 前置结论：内容底座只能是 CC0 公有领域 + 自有 AI 生成 + UGC 授权 + 商业采购授权，**不得**转载 Unsplash / Pexels / Pixabay

**v1.4.49 追加**：登记并按用户指定顺序 **3 → 1 → 2** 完成下一阶段迭代（应用版本发布后台化、PC 用户端沉浸式看图、移动端多样化看图与用户上传共享），见文末章节；已确认口径与落地迁移号（V26 / V27 / V28）同步在该章节。

**v1.4.1 追加**：①首版明确不收费，但须按 5.5 预留权益接口与埋点，避免阶段 5 的改动贯穿三端；②持久层定为 **Spring Data JPA + Hibernate 7**，不使用 MyBatis，检索主路径改用 native query（见 7.6）；③文件存储首版走**本地磁盘**，通过 `StorageService` 抽象保证可平滑切 OSS（见 7.7），成本表相应下调。

**v1.4 说明（开工基线修订）**：本版落实四项修订——①技术基线改为 **Spring Boot 4.x + JDK 17**（Spring Boot 4.0 起仍保留 Java 17 兼容基线，官方推荐最新 LTS，本项目按团队环境取 JDK 17）；②两个高风险项经评估判定为「可控、但必须前置处置」，结论与处置分别写入 3.3 与 6.3；③首版范围**保留 PC 用户端与管理端**，排期按个人投入重估，见第二部第四章；④补充五处易返工的实现约束，见 7.4。

**v1.2 说明**：在 v1.1 技术路线基础上，结合个人全栈开发、Windows + VS Code、安卓 APK 优先、中国大陆单机首发、后续海外扩展的实际情况补充实施方案。原文技术选型保持不变；本补充章节中对开发排期、首发范围、部署规模和商业化时机的说明，优先于原第八、九章中按多人团队估算的内容。

**v1.1 变更**：技术选型改为 Spring Boot 主方案（NestJS 转备选）；新增第三章「内容源与授权细则」；新增 adapter 输出契约与 `rights_flags` 字段定义；架构拆出独立图像 worker；补充 React 工程纪律与 OpenAPI 契约要求。

---

## 一、竞品对比

数据采集于 2026-12-14，来源为 App Store 商品页、Google Play 榜单、Zedge 上市公司财报。

| 维度   | 图凌（对标）                          | Zedge                           | Backdrops     | Walli                | 谷歌壁纸    |
| ---- | ------------------------------- | ------------------------------- | ------------- | -------------------- | ------- |
| 主体   | 厦门特凌科技                          | Zedge, Inc.（美股 ZDGE）            | 独立团队          | 独立团队                 | Google  |
| 平台   | iOS / Android                   | iOS / Android                   | iOS / Android | iOS / Android        | Android |
| 规模   | 图形设计类 #138，115 评分               | 7.21 亿安装 / 1960 万 MAU           | Play 榜常年高分    | 社区驱动                 | 系统级预装   |
| 内容来源 | 社区投稿 + 插画师/摄影师/设计师合作 + 版权机构     | 创作者上传（需税表、验证卖家）                 | 团队原创独家        | 艺术家投稿                | 自有 + 合作 |
| 免费额度 | **游客每日 3 张 1920×1080**          | 免费+广告，看广告解锁                     | 免费+广告，部分图库锁定  | 免费+广告，限 4K 下载次数      | 全免费     |
| 会员形态 | 凌VIP：4K/8K 原图、无损导出、批量保存、去水印、云同步 | Zedge+ $4.99/月、$19.99/年、$1.99/周 | Pro $3.99     | 年/终身订阅               | 无       |
| 积分体系 | 签到、积分、下载额度、等级                   | 积分包 $0.99/500，创作者分成             | 无             | 无                    | 无       |
| 广告   | 较少（强调干净）                        | 主要收入来源                          | 有             | 有                    | 无       |
| 特色功能 | 壁纸管家（定时自动换）、以图搜图、色系筛选、图文社区、图集专题 | 铃声+壁纸+AI 生成音频                   | AI 壁纸生成、视差动效  | 自动换壁纸播放列表、TikTok 式竖滑 | 每日自动更换  |
| 变现效率 | 未公开                             | **ARPMAU $0.115/季度**，订阅收入占比上升中  | —             | —                    | 不计      |

**关键数据解读**：Zedge 是全球规模最大的同类平台，1960 万 MAU 的季度总收入 830 万美元，折合**每用户每季度 0.115 美元、每年约 0.46 美元**。这是整个品类的天花板量级——壁纸是低频、低付费意愿的工具型应用，变现靠规模而非客单价。

---

## 二、商业判断（必须先想清楚的三个事实）

1. **ARPU 极低，百万 MAU 才够看**。按 ARPMAU 0.46 美元/年估算，10 万 MAU 年收入约 4.6 万美元（约 33 万元人民币）。若团队 2 人，仅人力成本就难以覆盖。**这意味着：要么接受小体量精品路线（垂类+高客单），要么准备买量做规模（需资金）。**
2. **内容成本是生死线，不是加分项**。主流审美素材（美女、二次元、潮流）几乎全部有版权，CC0 源覆盖的是艺术、文物、航天、自然——这是差异化机会，也是天花板。
3. **竞品常见付费转化点是"更高清 + 更省事"**。图凌等竞品采用免费额度与高分辨率/批量下载权益区分；这仅作为竞品观察，不代表本项目首版策略。本项目首版统一免费提供 1080p 配额，不开放 4K 下载；阶段 5 是否推出付费权益另行评估，不能通过收回首版已承诺的免费权益来制造付费点。

**建议定位**：不做"另一个图凌"（正面对抗需要版权采购资金），&#x505A;**「公有领域艺术 + AI 生成」的精品壁纸库**——素材零授权成本、可商用、可收费，审美走"艺术馆/天文/极简"垂类，用 AI 生成补齐二次元与潮流缺口（生成内容版权归自己）。

---

## 三、内容源与授权细则

### 3.1 可用的四类底座

| 底座           | 能否免费分发   | 能否带广告 | 能否收费 | 获取成本  |
| ------------ | -------- | ----- | ---- | ----- |
| CC0 / 公有领域   | 可以       | 可以    | 可以   | 零授权费  |
| 自有 AI 生成     | 可以（版权归己） | 可以    | 可以   | 模型调用费 |
| UGC + 上传授权协议 | 可以（按协议）  | 可以    | 可以   | 审核人力  |
| 商业采购授权       | 按合同      | 按合同   | 按合同  | 采购费   |

### 3.2 CC0 四家的具体边界

| 源                            | 授权与体量                            | 允许再分发        | 必须注意                                                                                                                           |
| ---------------------------- | -------------------------------- | ------------ | ------------------------------------------------------------------------------------------------------------------------------ |
| **The Met Open Access**      | CC0，约 49.2 万张（占馆藏约 51%）          | 可以，无需申请、无需署名 | **现代与当代艺术 99% 有版权**（14,696 件中仅 203 件 CC0）；只取 `isPublicDomain: true`。**搜索端点为 `/v1.1/search`，对象端点为 `/v1/objects/{id}`（两个版本号不一致，见 3.2.1）** |
| **NASA**                     | 美国境内一般不受版权保护                     | 可以           | ① NASA 徽标、Logotype、标识**不在公有领域**（14 CFR Part 1221），不得用于 App 图标/品牌 ② 不得明示或暗示 NASA 背书 ③ **第三方版权素材需单独授权**（页面标注权利人） ④ 含可识别人物商用涉及肖像权 |
| **Art Institute of Chicago** | CC0（`is_public_domain: true`）    | 可以           | 只取公有领域标记的条目；**当前网络下 API 被 Cloudflare 挑战拦截**（见 3.2.1）                                                              |
| **Cleveland Museum of Art**  | CC0（`share_license_status: CC0`） | 可以           | 同上；`_web` 约 900–1500px，做 2K 需取 `_print` 或 IIIF                                                                                  |

The Met 的 Open Access 页面将 AIC、Cleveland、Smithsonian、National Gallery of Art 列为 peer organizations，共用 CC0 体系与相近的 API 规范，接一家等于摸清四家。

#### 3.2.1 源可用性实测（2026-12-14）

只测「接口能否取到数据」，不含主观审美判断（审美见 3.4）。

| 源 | 端点版本 | 实测 | 处置 |
|---|---|---|---|
| **The Met** | search `v1.1` / objects `v1` | **可用**。v1 搜索已于 **2026-10-01 退役**（HTTP 410），返回体明确指向 v1.1（Elasticsearch 实现）；对象端点仍为 v1 | **主源**（体量最大） |
| **Cleveland** | `openaccess-api.clevelandart.org` | 可用 | 主源 |
| **NASA** | `images-api.nasa.gov` + `images-assets.nasa.gov` | 可用；`~medium` 仅 1280px | 主源，必须取 `~orig` |
| Art Institute of Chicago | `api.artic.edu` | **403**，Cloudflare「Just a moment」挑战页，换 UA 无效 | 暂不可用 |
| Library of Congress | `www.loc.gov/?fo=json` | **403**，同上挑战页 | 暂不可用 |
| Wikimedia Commons | `commons.wikimedia.org/w/api.php` | 连接层失败（代理与直连均不通） | 暂不可用 |
| Europeana | `api.europeana.eu` | **401**，需免费 key | 可补，需注册 |
| Smithsonian | `api.si.edu` | **403**，需 api.data.gov key | 可补，需 key |

**结论：当前可稳定采集 3 家（Met / Cleveland / NASA），其中 Met 独占 49 万 CC0，是体量主力。** 早前基于 v1 搜索端点 410 得出的「仅两家可用」属误判，已更正——Met 只是迁址，不是下线。

两个易踩的接口细节：

1. **Met 的搜索与对象端点版本号不同**（`v1.1/search` + `v1/objects`）。开发时若只记一个前缀，会出现「搜得到、取不到」，报 404。
2. **v1.1 的 `medium` 参数只接受单值**。写成 `medium=Paintings|Prints` 会被当作字面量求交集，命中数从 4104 骤降到 31。多介质需分次查询后合并。

**公有领域占比实测**：对 48 条对象抽样（4 组关键词 × Paintings/Prints），`isPublicDomain: true` 占 **75%**，且与介质和年代强相关——版画类中 1920 年代植物图谱几乎全部 `false`（仍受版权保护），东亚册页、浮世绘、古典版画多为 `true`。说明 `isPublicDomain` 过滤必须逐条判断、不能按源或按类目批量推定。

### 3.3 采集过滤规则（可直接落到 adapter 配置）

1. 只收 `isPublicDomain = true` / `share_license_status = CC0` 的条目，其余一律不入库。
2. 排除 `media_type = photograph` 且含可识别人物的条目，规避肖像权与形象权争议；只收绘画、版画、纹样、纺织品图案、天体影像。
3. NASA 条目过滤掉带第三方版权标注（credit line 含 © / Copyright）的记录。
4. 每条记录写入时固化 `license`、`license_url`、`source_page`、`fetched_at` 四个字段，不可编辑，只能追加。
5. 排重采用双策略：同源同 ID 直接去重；跨源再用 `pHash` 汉明距离 ≤ 6 辅助判定，并保留人工合并入口。单靠 pHash 会同时漏判（同作品不同扫描件距离偏大）与误判（不同作品碰撞）。
6. **内容安全预筛（中国大陆上线的硬门槛）**：入库前调用内容审核 API（阿里云内容安全 / 腾讯云天御）逐张检测，命中即不入库。含裸露人体的古典雕塑与绘画须按应用商店审核尺度处理，而非美术馆尺度。预期可用素材量减少 **20%–35%**，内容体量目标需按此折扣重估。
7. **人工复核闸门**：机器审核通过的边界样本（人体、宗教、政治符号）仍需人工确认，结论写入审核记录；该记录是遭遇投诉时的第一手依据。
8. **品类过滤（决定审美的第一道闸）**：只收「铺满型图像」——绘画/版画中的风景、植物、抽象、连续纹样；天体摄影中的星系、星云、地球弧线。**排除「单物件 + 影棚底」**：陶器、青铜器、金饰、铠甲、雕塑、织片残片的记录照，这类图去掉灰色背景后只剩孤立物体，无法构成壁纸。
9. **比例过滤**：优先 `h/w ≥ 0.85`（竖版或近方形）。横图裁成 9:19.5 会损失 50% 以上构图；方形图在竖版画布里只能模糊填充，效果打折。
10. **分辨率门槛**：长边 ≥ 1200 才入库做 1080p 派生；做 2K 需 ≥ 2400。NASA `~medium` 仅 1280px，**必须取 `~orig`**（多为 3000–8000px）；Cleveland `_web` 约 900–1500px，需取 `_print` 或 IIIF 大图。
11. **排除伪色科学成像**：紫红蓝等 false-color 合成图（如部分星系 X 射线合成图）属科学图像，不是美学素材，人工筛除。

### 3.4 素材可用性实测（2026-12-14）

用 Cleveland + NASA 实抓 216 张 CC0 素材，走完整加工链路（下载 → 竖版裁切/模糊填充 → 调色），得出可用率。

| 指标 | 数值 |
|---|---|
| 采集样本 | 216 张（Cleveland 151、NASA 65） |
| 通道分布 | 艺术 94、天文 65、极简 57 |
| 类型分布 | 摄影 66、绘画 34、陶瓷 26、版画 26、织物 24、蕾丝 14、金属 7、雕塑 4 |
| **三重过滤后合格** | **47 张（22%）** |

**结论：路线成立，但可用率仅约 22%，采集体量需按 4–5 倍估算。**

正面证据：一幅竖版植物抽象绘画（Cleveland「Morning Glory with Black」）裁切后满屏、留白优雅，完全达到当代极简壁纸水准；星系与地球弧线类天体照片裁切后氛围良好。

反面证据（占比最大）：

- 陶罐、青铜马、金饰砝码等「器物 + 灰白影棚底」，做成壁纸像商品图，观感完全不可用；
- 织物残片边缘不规则、质感陈旧，模糊背景呈浑浊棕色；
- 伪色天文图（紫红蓝）是科学成像，不适合做壁纸。

**对项目的影响（供给参数，不是架构结论）**：要凑 5000 张「可用」壁纸，API 型适配器需采集 **2–2.5 万张**原始素材并过三重过滤，采集与审核工作量约为原估的 4–5 倍。

这是**单个适配器的有效供给率**，反映的是「博物馆影像的拍摄目的 ≠ 壁纸的视觉目的」，属于选材与运营参数；它**不构成架构限制**——同一套入库管道下增加一个 `generate` 适配器即可把有效供给补到接近 100%，管道、审核、归档链路均无需改动（见 6.2）。因此结论应表述为「CC0 的可用率决定了它与生成内容的配比」，而不是「路线要换」。

### 3.5 禁止源

Unsplash / Pexels / Pixabay 三者均不得作为**对外发布**的内容源，无论商业模式如何设计。条款依据与三个常见误区见附录 A。

#### 3.5.1 受限来源的技术接入（私有归档模式，2026-12-15 增补）

结论先行：**适配器层支持接入，但入库即非公开，系统层面锁死不可发布**。这样内部可用（参考、选型、风格对比），对外分发仍满足许可边界。

| 约束 | 实现 |
|---|---|
| 适配器 | 仍走 `adapter_type=api`，`normalize` 返回 `RightsFlags.restricted()`（分发/商用/修改全 false） |
| 可见性 | `images.visibility` 新字段（`public` / `private`），与 `status` 正交；权利不可分发时由 `Image.create()` 强制降级为 `private`，即使调用方传 `public` |
| 状态 | 非公开条目直接落 `status=PRIVATE`，**不进审核队列**，不进公开派生与 CDN 路径 |
| 上架闸门 | `Image.publish()` 校验 `visibility=PUBLIC` 且 `isDistributable()`，否则抛异常；属于实体级硬闸门，不依赖运营遵守 |
| 查询隔离 | 公开列表查询同时过滤 `status='PUBLISHED' and visibility='public'`（纵深防御）；后台私有检索单独走 `findPrivatePageByKeyset`，不得用于 C 端接口 |

**三条必须清醒的边界**：

1. 「非公开」只解决**再分发**，不解决 **API 条款**。Unsplash API Guidelines 要求热链图片、禁止批量抓取留存；以 API 批量下载建私有库仍可能违反其 API 条款（后果是 key 被封），接前须与法务/条款逐条核对，且限定为小规模内部参考。
2. 私有库**不得**用于 AI 训练、相似检索对外服务、或经二次加工后再分发——这些已超出「内部参考」范围。
3. 这批素材入库必须带 `provenance`（来源页、许可原文链接、抓取时间），一旦来源方要求下架，可按 `source` 批量 `disable` 或物理清除。

---

## 四、产品架构

```
┌──────────────────────────────────────────────────────┐
│  客户端                                               │
│  安卓 App（Flutter）浏览/下载/收藏/会员                 │
│  PC Web（React）大图浏览/批量下载/收藏同步              │
│  管理端 Web（React + Ant Design Pro）                  │
└───────────────────────┬──────────────────────────────┘
                        │ HTTPS / JSON（OpenAPI 契约）
┌───────────────────────▼──────────────────────────────┐
│  业务 API：Spring Boot 3 (Java 17+)                    │
│  鉴权 · 内容 · 收藏 · 配额 · 订单 · 会员权益 · 运营      │
├──────────────────────────────────────────────────────┤
│  任务队列（Redis / MQ）                                │
├──────────────────────────────────────────────────────┤
│  图像 Worker：Node + Sharp (libvips)                   │
│  采集拉取 · pHash 去重 · 裁切调色 · 多尺寸派生 · 转码    │
├──────────────────────────────────────────────────────┤
│  数据层                                               │
│  PostgreSQL（元数据/用户/订单）                        │
│  Redis（配额计数/会话/榜单）                           │
│  文件存储：本地磁盘（首版）→ OSS/COS + CDN（可切换）    │
└──────────────────────────────────────────────────────┘
```

**为什么把图像处理拆出去**：Java 侧 ImageIO 处理大图偏慢，而 Sharp 封装 libvips，在 4K 图裁切与转码上吞吐明显更高、内存更可控。拆成 worker 后，Java 只承担事务型业务，两边都用各自最合适的工具。

**Worker 与 Java 的数据写入边界（强制规则）**：Node + Sharp Worker 只负责文件处理和计算，包括拉取/读取文件、格式校验、裁切、转码、多尺寸派生、pHash/标签等计算；Worker 不直接写 PostgreSQL 业务表（尤其不得直接写 `cms_images`、`ingest_sources` 等业务表）。Worker 将处理结果、文件对象 key、尺寸、hash、处理状态等结构化结果通过任务结果/消息返回；由 Java API 或 Java 任务消费者统一校验并写入业务表。对象存储文件生成与数据库事务无法天然构成一个原子事务，因此 Java 侧必须以任务 ID/幂等键处理重复回调，并提供失败重试、孤儿文件清理和定期对账机制，避免出现文件已生成但业务记录未更新且无法追踪的情况。

---

### 4.1 工程结构：应用与模块分离

后端采用 Maven 多模块，模块划分对齐限界上下文，而非技术分层（不建 `controller/service/repository` 三件套大目录）。

| 模块 | 职责 | 对外暴露 |
|---|---|---|
| `wallora-common` | 统一响应、错误码、异常基类 | `ApiResponse` / `ErrorCode` / `BusinessException` |
| `wallora-storage` | 存储抽象与本地实现 | `StorageService`（上层只依赖接口） |
| `wallora-account` | 用户、设备指纹、登录 | 账号查询服务 |
| `wallora-content` | 图片、分类、标签、专题 | 内容查询服务与仓储 |
| `wallora-ingest` | 采集适配器，按 `spi`（SPI 与注册表）/ `model`（数据契约）/ `config`（YAML 与库内配置加载）/ `adapter.{api,site,directory}`（三类实现）/ `support`（共用工具）分层；各包 `package-info` 声明职责与依赖方向，由 `ModuleBoundaryTest` 的 3 条 ArchUnit 规则固化 | `IngestAdapter` / `AdapterDefinitionProvider` / `IngestAdapterRegistry` |
| `wallora-pipeline` | 入库编排：九段管道、批次与逐条状态机、落库 | `IngestPipeline`（依赖 ingest / content / storage） |
| `wallora-quota` | 配额与权益判定 | `EntitlementService` |
| `apps/server` | 装配、配置、对端接口、数据库迁移 | 无业务规则 |

**三条硬约束**：

1. **依赖单向**：`apps/server → modules/* → wallora-common`。模块之间不反向依赖，不共享实体。
2. **实体不出模块边界**。`wallora-content` 的 `Image` 实体不允许被 `apps/server` 或其他模块直接引用；跨模块取数走对方暴露的查询接口或 DTO。否则一次表结构改动会穿透全工程。
3. **`apps/server` 不放业务判断**。配额、授权、归档规则都在模块内，`apps/*` 只做参数校验、调用与组装响应。这条决定了将来加第二个应用（如后台独立网关）时是否需要复制逻辑。

**根 POM 不继承 `spring-boot-starter-parent`**：改为导入 `spring-boot-dependencies` BOM 获取版本，插件版本在 `pluginManagement` 中自行锁定。好处是自有坐标、构建配置与发布流程不受 Spring 父 POM 约束；代价是 `spring-boot-maven-plugin` 的 `repackage` 执行需在应用模块显式声明（已配）。

## 五、功能清单

优先级：**P0 = 首版必须有**，P1 = 上线后 1-2 个月，P2 = 有余力再做。

### 5.1 服务端

| 模块    | 功能                                  | 优先级 |
| ----- | ----------------------------------- | --- |
| 账号    | 游客（设备指纹）、手机号/邮箱登录、第三方登录、Token 刷新、注销 | P0  |
| 内容    | 图片元数据、分类树、标签、专题/图集、多尺寸地址、许可信息与权限位   | P0  |
| 检索    | 关键词搜索、分类筛选、色系筛选、分辨率筛选、标签聚合、相似推荐     | P0  |
| 下载配额  | 游客每日 3 张、注册用户每日 10 张；首版均仅提供 1080p 下载 | P0  |
| 收藏    | 收藏/取消、收藏夹分组、跨端同步                    | P0  |
| 订单与权益 | 商品配置、下单、支付回调、订阅周期、权益校验、退款；首版暂不启用，阶段 5 再启用 | P2（阶段 5） |
| 内容采集  | **统一入库管道（九段）+ 五类适配器**（api / site / upload / directory / generate）、增量同步、状态机断点续跑、失败死信、许可快照与 provenance | P0  |
| 内容处理  | pHash 去重、CLIP 自动打标、多尺寸派生、EXIF 清洗    | P0  |
| 审核    | 待审队列、通过/驳回、批量操作、下架通道                | P0  |
| 运营    | 首页推荐位、专题编排、签到积分、任务、优惠券              | P1  |
| 统计    | DAU/MAU、下载量、转化漏斗、内容热度、留存            | P1  |
| 风控    | 配额防刷（IP+设备+账号）、盗链防护、异常下载告警          | P1  |
| 开放能力  | 上传（UGC）、举报、创作者分成结算                  | P2  |

### 5.2 安卓应用端

| 模块     | 功能                                           | 优先级 |
| ------ | -------------------------------------------- | --- |
| 启动与游客态 | 首屏瀑布流（不登录可看）、游客额度提示、登录引导                     | P0  |
| 浏览     | 双列瀑布流、分类页、专题页、详情页（大图+信息）、上下滑动切换              | P0  |
| 检索     | 搜索建议、历史、分类/色系/分辨率筛选                          | P0  |
| 下载     | 仅提供 1080p 下载、保存到相册、进度提示、额度不足引导；首版不开放 2K/4K/8K 下载 | P0  |
| 收藏     | 收藏、收藏夹、批量管理                                  | P0  |
| 设置壁纸   | 一键设为桌面/锁屏、裁剪适配                               | P0  |
| 账号     | 登录注册、个人中心、下载记录、浏览历史                          | P0  |
| 会员     | 商品页、支付、权益说明、恢复购买；首版不启用，阶段 5 再开发与接入支付 | P2（阶段 5） |
| 运营位    | 每日推荐、签到、积分、消息中心                              | P1  |
| 体验     | 图片预加载、离线缓存、深色模式、动效                           | P1  |
| 社区     | 评论、点赞、关注作者、投稿                                | P2  |

### 5.3 PC 用户端（Web）

| 模块 | 功能                                                 | 优先级 |
| -- | -------------------------------------------------- | --- |
| 浏览 | 瀑布流/网格切换、大图灯箱、键盘翻页                                 | P0  |
| 检索 | 搜索、多维筛选、排序                                         | P0  |
| 下载 | 首版仅提供 1080p 下载；2K/4K/原始分辨率及批量下载暂不开放                 | P0（仅 1080p） |
| 收藏 | 收藏夹管理、与安卓端同步                                       | P0  |
| 账号 | 登录、账号资料与基础设置                                       | P0  |
| 适配 | 常见桌面分辨率预设（1920×1080 / 2560×1440 / 3840×2160 / 带鱼屏） | P1  |
| 工具 | 尺寸裁剪器、多显示器适配预览                                     | P2  |

### 5.4 管理端（Web）

| 模块    | 功能                                | 优先级 |
| ----- | --------------------------------- | --- |
| 仪表盘   | 核心指标（DAU、下载、收入、转化率）、趋势图、待办        | P0  |
| 图库管理  | 列表/筛选、详情编辑（标题、分类、标签、许可）、批量改分类、上下架 | P0  |
| 采集任务  | 源配置、手动触发、任务日志、失败重跑、去重报告           | P0  |
| 审核队列  | 待审列表、大图预览、通过/驳回、批量操作              | P0  |
| 分类与标签 | 分类树维护、标签库、合并去重                    | P0  |
| 专题编排  | 拖拽排序、定时上线、封面设置                    | P0  |
| 用户管理  | 用户列表、详情、封禁、配额调整                   | P0  |
| 订单与会员 | 订单查询、退款、会员状态、商品与价格配置；首版仅预留设计，阶段 5 启用 | P2（阶段 5） |
| 运营配置  | 首页推荐位、Banner、签到规则、积分规则、优惠券        | P1  |
| 内容安全  | 敏感词、举报处理、下架记录                     | P1  |
| 权限    | 角色（超管/运营/审核）、操作日志                 | P1  |
| 数据报表  | 内容效果、渠道、留存、收入明细导出                 | P2  |

---

### 5.5 首版免费策略与付费口子预留

首版不收费，但权益判定、接口形态与埋点必须一次做对，否则阶段 5 的改动会贯穿服务端与两个客户端。

| 预留项 | 首版做法 | 阶段 5 需要改的 |
|---|---|---|
| 数据表 | `quota_products` / `quota_orders` / `quota_memberships` 建表但为空，Flyway V1 即包含 | 无需新增表，仅写入数据 |
| 权益判定 | `EntitlementService.check(user, variant)` 固定返回 `free` 档 | 只换实现，不改接口签名 |
| 权益接口 | `GET /api/v1/me/entitlements` 返回 `{tier, dailyQuota, maxVariant}` | 返回值真实化 |
| 下载响应 | 响应体固定包含 `tier`、`maxVariant` 字段 | 不改包结构，客户端无需升级 |
| 客户端 | 按 `tier` 渲染，不硬编码「是否 VIP」的判断分支 | 不加分支 |
| 埋点 | 记录 `quota_exceeded`（额度耗尽）、`variant_unavailable`（请求了更高分辨率） | 直接用于定价与转化分析 |

**为什么值得多花两天**：`quota_exceeded` 是唯一能回答「付费点该卡在哪一档」的数据源。没有它，阶段 5 的定价与配额设计只能靠猜；有了它，能直接看出 1080p 免费额度是否卡得过松或过紧。

**不做的事**：首版不建营销位、不建优惠券逻辑、不做支付回调骨架。空接口比错误实现的接口便宜——后者会带着错误的假设进入阶段 5。

---

## 六、数据模型（核心表）

```
users(id, phone, email, nickname, avatar, role, status, created_at)
devices(id, device_fp, user_id, last_ip, last_active_at)        -- 游客识别与防刷
images(id, title, category_id, media_type, width, height, ratio, dominant_color,
       license, license_url, rights_flags, source, external_id, source_page,
       fetched_at, provenance, original_key, status, quality_score, created_at)
                                                     -- 许可字段 + provenance 为举证核心
                                                     -- (source, external_id) 唯一索引
image_files(id, image_id, variant, width, height, format, size, storage_key)
tags(id, name, type, parent_id)
image_tags(image_id, tag_id, confidence, source)                 -- source: auto|manual
collections(id, title, cover_image_id, sort, publish_at, status) -- 专题/图集
collection_items(collection_id, image_id, sort)
favorites(id, user_id, image_id, folder_id, created_at)
favorite_folders(id, user_id, name, sort)
download_logs(id, user_id, device_id, image_id, variant, ip, created_at)  -- 配额与审计
products(id, name, type, duration_days, price, platform_sku, status)
orders(id, user_id, product_id, amount, channel, channel_txn_id,
       status, paid_at, refund_at)
memberships(id, user_id, product_id, start_at, end_at, status)
daily_quota(device_id, user_id, date, used_count)                -- 可落 Redis
sources(id, name, adapter_type, adapter_bean, enabled, config, last_sync_at)
                                                     -- 图源注册表：类型 + 参数 + 开关
ingest_batches(id, source_id, trigger, params, started_at, finished_at,
       n_discovered, n_fetched, n_published, n_skipped, n_failed)
                                                     -- 每轮采集的汇总与对账
ingest_items(id, batch_id, source_id, external_id, stage, status,
       attempts, last_error, raw_key, normalized, created_at, updated_at)
                                                     -- 逐条状态机，断点续跑的依据
audit_logs(id, admin_id, action, target_type, target_id, detail, created_at)
```

索引要点：`images(status, category_id, created_at)`、`image_tags(tag_id)`、`download_logs(user_id, created_at)`、`favorites(user_id, created_at)`。

### 6.1 `rights_flags` 字段定义

`JSONB` 存储，业务层只判断权限位，**永远不判断来源名**：

```json
{
  "can_commercial": true,
  "can_redistribute": true,
  "can_modify": true,
  "attribution_required": false,
  "territory": "global",
  "channel_limit": null,
  "expires_at": null
}
```

| 字段                     | 用途                               |
| ---------------------- | -------------------------------- |
| `can_commercial`       | 能否用于付费产品                         |
| `can_redistribute`     | 能否作为内容库对外分发（核心位，壁纸 App 必须为 true） |
| `can_modify`           | 能否裁切、调色、二次创作                     |
| `attribution_required` | 是否强制署名；为 true 时客户端必须展示作者         |
| `territory`            | 地域限制（商业授权可能限定国家/地区）              |
| `channel_limit`        | 渠道限制（例如「仅限本 App」「禁止线下印刷」）        |
| `expires_at`           | 授权到期时间（订阅式内容授权到期需自动下架）           |

**这一组字段是为「商业采购授权」预留的。** 采购来的内容通常不是自由使用，而是限定范围使用；若只表达「能/不能商用」，接授权源时无法记录限制，业务层会误判并导致超范围分发。

### 6.2 采集侧：一条入库管道 + 五类适配器

**架构判断：内容来源不是架构分支，而是适配器。** 系统只认一条入库管道；「网站抓取 / API 拉取 / 用户上传 / 目录扫描 / AI 生成」的差别全部被收敛在适配器内部，**入库后的去重、许可快照、派生、打标、审核、归类、上架对全部来源完全一致**。

这个划分的收益是：新增来源不改变数据模型、不改变审核规则、不改变客户端；移除来源只需把 `sources.enabled` 置 false，历史内容不受影响。

#### 五类适配器

| 类型 | `adapter_type` | 触发方式 | 典型实现 | 该类特有复杂度 |
|---|---|---|---|---|
| API 型 | `api` | 定时 / 关键词检索 | Cleveland、NASA，将来的 Getty / 视觉中国；常规 JSON 接口用声明式 `ApiProfile` | 配额与限流、游标分页、退避重试 |
| 站点型 | `site` | 定时抓列表页 → 详情页 | 具体网站的 HTML 解析 | 反爬与 UA/代理、页面结构变更、robots 与站点条款、选择器需可配置 |
| 上传型 | `upload` | 用户或运营提交 | UGC、运营补图 | 病毒与畸形文件扫描、EXIF 剥离、上传授权协议留档 |
| 目录型 | `directory` | 扫描本地/挂载目录 | 素材盘批量导入、历史库迁移 | **无元数据**，需从路径与文件名推断，且必须人工补标 |
| 生成型 | `generate` | 任务驱动（模板化 prompt） | AI 生成壁纸 | 无外部权利人，但有模型/参数溯源需求；生成内容同样必须过审 |

**AI 生成是第五类适配器，不是第二条链路。** 它与其它四类的唯一实现差异只在 `acquire` 段——不发起下载，而是调用生成服务产出二进制；`rights_flags` 按自有创作给定全集权限；`normalize` 必须把 `model`、`prompt`、`seed`、`generated_at` 写进 `provenance`，用于复现与合规举证。

因此「CC0 可用率 22%」是 **API 型适配器的供给参数**，属于运营指标，**不是系统能力缺口**。它影响的是采集量规划与审核人力，不影响架构是否成立；补充生成型适配器即可在不改管道的前提下把有效供给拉到 100%。

#### 6.2.1 站点型适配器（HTML 提取）规范

**原则：无 API 的站点一律用声明式配置（`SiteProfile`），不写 Java 类。** 一个站点一段 YAML：
`listUrlTemplate`（支持 `{query}` / `{page}`）、`itemSelector`、`linkSelector`、`imageSelector`（含 `imageAttr`，懒加载站用 `data-src`）、`titleSelector`、`authorSelector`、`detailImageSelector`（图片只在详情页时用）、`maxPages`、`license`、`licenseUrl`、`redistributable`、`attributionRequired`、`delayMs`。

新增站点的成本是「填一段配置 + 跑一次 discover 验证」，不是一次开发。

**六条硬约束（已落到代码，不是建议）**：

1. **`license` 必填**。缺许可字段的站点配置在启动/实例化时直接抛错，不允许「先抓了再补」。
2. **先过 robots.txt**。`RobotsGuard` 按 origin 缓存规则，Disallow 命中的列表页直接失败、命中的单条链接跳过；4xx/5xx 与网络异常按失败记录，不绕过。
3. **请求有间隔**。`delayMs` 默认 800ms，翻页与抓图前均等待；4xx 不重试，仅 5xx/网络异常重试 2 次（指数退避）。
4. **不伪装浏览器**。UA 明示 `WalloraBot`；不伪造 Referer/Cookie，不做登录态模拟。
5. **权利默认受限**。`redistributable` 默认 `false` → `RightsFlags` 全部禁止分发 → 入库即 `visibility=private` / `status=PRIVATE`，与 3.5.1 一致。只有确证该站许可允许再分发时才可改 `true`，且须把许可原文地址写入 `licenseUrl`。
6. **尺寸从图片字节解析**（`ImageDimensions`），不信任 HTML 上的宽高属性；解析失败按失败记录。

**明确不支持的场景**（不要用「猜 JSON 接口 / 绕过登录 / 伪造 UA」的方式绕过）：

- 列表由 JavaScript 异步渲染、HTML 里没有数据的页面；
- 需要登录或付费才能看到的内容；
- 有反爬挑战（Cloudflare 等）的站点——这类站点即使能绕过也违反其条款。

需要 JS 渲染时，应当作为**独立评估项**（无头浏览器 worker，单独配额与频率限制），不在 site 适配器里夹带。

**候选站点面**（仅列举可被本机制覆盖的类型，不是许可结论）：Burst、Kaboompics、Picjumbo、StockSnap、Life of Pix、ISO Republic、Gratisography、Reshot、PxHere、Pixnio、Public Domain Pictures 等。这些站点的许可差异很大，**多数同样禁止在壁纸平台再分发**——接入前逐站读条款，`license` 原文照抄，`redistributable` 默认 false，拿不准就不接。

**接口式来源照旧走 `api` 型**：Wikimedia Commons、Openverse、Smithsonian、Europeana、Rijksmuseum、Harvard、NYPL 等提供官方 API 与 key 申请，比抓 HTML 稳定，优先接 API；API 有批量与限流条款，同样受 3.5.1 约束。

#### 6.2.2 声明式 API 适配器与配置双来源

**原则：API 型适配器的本质是「一次 HTTP 请求 + 一次 JSON 解析」，能声明式表达的就不写 Java 类。** 与站点型 `SiteProfile` 对称，新增 `ApiProfile`（`DeclarativeApiAdapter` 解释执行），覆盖 method、baseUrl + path、查询参数、请求头、POST JSON 请求体、页码分页、字段路径与许可闸门。

**配置字段（YAML 与数据库同构，键名 kebab-case）**：

| 字段 | 作用 |
|---|---|
| `name` / `display-name` | 图源标识（= `sources.name`，小写字母/数字/`-`/`_`，2–63 位）与展示名 |
| `base-url` + `path` | 接口地址；图片字段若为相对路径，按 `base-url` 解析为绝对地址 |
| `method` | `GET`（默认）或 `POST`；POST 必须配 `body`，GET 不得配 `body` |
| `params` | query string 参数，值支持模板变量与 `${ENV}`；顺序即拼装顺序，统一 URL 编码 |
| `headers` / `image-headers` | 发现请求的附加头 / 图片下载的附加头，值支持 `${ENV}`；**发现请求的密钥头默认不带往图片主机**，除非显式配 `image-headers` |
| `body` | POST 的 JSON 请求体模板（支持嵌套对象/数组）；纯占位符数值变量按 JSON 数字发送 |
| `pagination` | `page-param` / `size-param` / `start-page` / `default-size` / `max-pages`；不配 `page-param` 即单次请求 |
| `items-path` + `fields` | 数组所在路径；`fields.external-id`（必填）、`fields.image-url`（路径列表，按序回退）、`title` / `author` / `source-page` |
| `license-field` + `license-allowed` | 许可闸门：条目该字段值命中允许列表（忽略大小写）才可分发；配置了 `license-field` 必须同时给 `license-allowed` |
| `license` / `license-url` | 许可名称（必填）与条款地址 |
| `redistributable` / `attribution-required` | 默认 `false` / `true`；最终可分发 = `redistributable && 许可闸门通过`，否则 `RightsFlags` 全禁分发、入库即 PRIVATE |
| `category-hint` / `delay-ms` | 分类线索；请求间隔（默认 500ms，0 可用于测试） |

**模板与路径语法**：

- 模板变量：`{query}`、`{page}`、`{pageSize}`、`{maxResults}`，仅可用于 `params` 与 `body` 字符串；出现未知变量（如拼错成 `{q}`）在解析配置时即报错，不静默发出 `{q}`。
- 密钥引用：`${ENV_NAME}` 只写变量名，真实值从进程环境变量读取；引用未设置的变量在创建适配器（保存配置 / 加载库配置）时报错，**密钥不入 YAML、不入数据库**。
- JSON 路径：点路径 + 数组下标，如 `data`、`images.print.url`、`creators[0].description`；路径不存在返回空，不抛异常；条目缺 `external-id` 或图片地址则跳过该条。

**覆盖边界**：需要请求签名、OAuth 刷新、游标 token 递推、GraphQL 变量动态拼装、响应解密等特殊逻辑的 API，仍写专用适配器类（`ClevelandAdapter` / `NasaAdapter` / `MetAdapter`），不把脚本逻辑塞进配置。声明式与专用类产出同一个 `IngestAdapter` 接口，管道无感知。

**配置来源与优先级（三层）**：

| 顺序 | 来源 | 生效方式 | 冲突处理 |
|---|---|---|---|
| 1（最高） | 数据库 `sources.config`（jsonb，与 YAML 同构） | 管理接口写入后注册表 `reload()` 即时刷新，不重启 | 同名覆盖代码 / YAML 定义；新名追加；单行无效只跳过并记警告，同名默认定义继续生效 |
| 2 | YAML `wallora.ingest.sites` / `wallora.ingest.apis` | 随配置发布，启动/刷新时加载 | 与代码 Bean 或其他声明式源重名 → 启动即失败（配置错误不带到运行期） |
| 3 | 代码 Bean（三家 API 专用适配器） | 随代码发布 | 同上，重名即失败 |

**库内配置的运营规则**：

- `sources.config` 为空的行是管道自动登记的运行镜像，不参与定义；为非空即为「库内定义」，`enabled=false` 时该行既不产生适配器，管道也拒绝按该源运行（`INGEST_SOURCE_DISABLED`，HTTP 409）——对代码 / YAML 源同样是停用开关。
- `config.name` 必须与 `sources.name` 一致（新增时服务端自动补齐）；`adapter_type` 仅 `api` / `site` 可声明式定义，`upload` / `directory` / `generate` 由代码 Bean 提供。
- 保存前按运行时同一解析链路校验（反序列化严格模式：未知键报错、必填校验、模板变量、`${ENV}` 可解析、可构建适配器），不合法返回 400 且不写库。
- 定位：**运营在库里调参/加源，不重启；版本化的稳定定义仍可留在 YAML/代码**。库内覆盖属有意设计，不是旁路：写入即生效、无效即回退到下层定义。

**声明式适配器的硬约束**（与站点型一致，已落代码）：

1. `license` 必填、`redistributable` 默认 `false`、`license-field` 命中才可分发；
2. 请求有间隔（默认 500ms）、4xx 不重试、仅 5xx/网络异常重试 2 次；
3. 发现请求头（可能含密钥）默认不带到图片下载；
4. `name` 受限字符集，因为它进入对象存储 key（`images/{source}/...`）与 `images.source`。

#### 统一入库管道（九段）

| 段 | 产出 | 关键约束 |
|---|---|---|
| 1 discover | `Candidate[]`（外部 ID + 轻量元数据） | **先查重再取内容**：已有同 `(source, external_id)` 直接跳过，避免无效请求与配额浪费 |
| 2 acquire | 二进制 + 原始元数据 | 限流与指数退避；原始响应存 `raw_key`，为可重放留档 |
| 3 verify | 通过/拒绝 + 原因码 | 可解码、非占位图、长边 ≥ 1200、`h/w ≥ 0.85`、品类准入（见 3.3） |
| 4 normalize | `NormalizedItem` | 映射到统一字段，并计算 `rights_flags`；适配器不得自定义字段 |
| 5 fingerprint | pHash + 尺寸签名 | 同源外部 ID 硬去重；pHash 汉明距离 ≤ 6 作辅助合并，保留人工合并入口 |
| 6 store | `original_key` | 只经 `StorageService`（见 7.7）；**只存 key 不存 URL** |
| 7 derive | 多尺寸派生图 | 交 Node worker 异步处理；worker 不写业务表，元数据由 Java 落库 |
| 8 tag & classify | 标签 + 分类挂载 | CLIP 结果收敛到受控枚举；**分类在此统一决定，适配器最多给 `category_hint`** |
| 9 review | published / rejected | 内容安全预筛 + 人工闸门（见 6.4） |

第 8 段是必须强调的一条：**归档口径只能有一处**。若允许每个适配器各自决定分类，接第五个源时就会出现六套分类逻辑，前端频道随之分裂。适配器只提供线索，归类权归管道。

#### 状态机与四项保证

```
discovered → fetched → normalized → stored → derived → tagged → pending_review
                                                                  ├→ published
                                                                  ├→ rejected
                                                                  └→ failed（可重试/死信）
```

「保证图片入库、分类归档」这句要落成下面四条可验证的性质，否则只是一句愿望：

1. **幂等**：`(source, external_id)` 唯一索引 + 指纹表；同一批次重跑任意次结果一致，不产生重复内容。
2. **断点续跑**：每段完成即写 `ingest_items.stage`；失败只重跑该段及之后，不重头抓取。
3. **可重放**：原始响应留 `raw_key`、规范化入参留 `normalized`；调整规则（如比例门槛、品类白名单）后，**可对历史批次重算**，不必重新消耗来源配额。
4. **失败隔离**：单条失败进死信并记录原因码，不阻塞批次；批次结束产出对账报表（discovered / fetched / published / skipped / failed 及失败分布）。

#### 适配器接口（Java）

```java
interface IngestAdapter {
    String sourceKey();                                  // 对应 sources.name
    List<Candidate> discover(DiscoverRequest req);       // 只回候选，不取内容
    FetchedAsset acquire(Candidate c);                   // 取或生成二进制
    NormalizedItem normalize(Candidate c, FetchedAsset a); // 统一字段 + rights_flags
}
```

`discover` 返回 `Candidate` 而非完整条目，是这套抽象成立的关键：API 型可只回 id、目录型只回路径、生成型回「prompt + seed」，把「取什么」与「取回来怎么描述」解耦，九段管道才能对所有来源一视同仁。

新增一个来源的成本 = 能声明式表达的（站点、常规 JSON API）加一段配置（YAML，或管理端写库热生效）；需要签名算法或特殊分页的写一个实现类。两种方式都**不改数据模型、不改审核链路、不改客户端**。


### 6.3 扩展性预留（三个必须做对的解耦点）

1. **分类与标签是数据，不是枚举**。`category_id` 指向分类表，前端频道、筛选维度、专题全部从库里读。新增「二次元」「游戏」只需插一行 + 采内容，无需发版。
2. **许可用权限位表达，不用字符串**。见 6.1。若写成 `if license == 'CC0'`，接入商业授权时每个判断点都要改，且极易漏改导致违规分发。
3. **采集侧按「一条管道 + 五类适配器」设计**（见 6.2）。来源差异只在适配器内部，归类口径统一在管道第 8 段；派生规格（400/1080/2560/original，WebP/AVIF）存配置表，加尺寸不改代码。

`media_type` 留默认值 `image`，为将来视频/GIF 预留，但**首版不实现媒体类型分支**——过早抽象会把图片链路复杂化，收益为零。

### 6.4 三类扩展的成本边界

| 扩展类型   | 举例                  | 成本性质          | 实际代价                                     |
| ------ | ------------------- | ------------- | ---------------------------------------- |
| 主题扩展   | 新增「游戏」「二次元」分类       | **运营成本**      | 零开发，只需采内容 + 配审核规则                        |
| 来源扩展   | 新增 API / 站点 / 目录 / 上传适配器 | **开发成本（小）**   | API 型与目录型半天，站点型 1–3 天（取决于反爬与结构稳定性）；均不改数据模型 |
| 生成能力接入 | 接入一个生成服务作为 `generate` 适配器 | **开发成本（小）+ 调用成本** | 1–2 天；差异仅在 `acquire` 段，管道与审核完全复用 |
| 内容权属扩展 | 接入 Getty / 视觉中国正版授权 | **资金 + 法务成本** | 若 `rights_flags` 已做对，开发 3–5 天；主要成本是采购与合同 |
| 形态扩展   | 动态壁纸、视频壁纸           | **开发 + 带宽成本** | 3–4 周，转码链路与 CDN 流量成本约翻倍                  |
| 生产模式扩展 | UGC 上传、创作者分成        | **开发 + 审核人力** | 2–3 周开发，审核成本随内容量线性增长                     |
| 端扩展    | iOS 客户端             | 开发成本          | 4–6 周                                    |

**结论**：架构按「可承载所有图片主题」设计，运营按「垂类深耕」推进。前者是系统属性，后者是产品选择，两者不冲突。

### 6.5 生成型适配器的成本边界

其余四类适配器是**固定成本**（开发 + 服务器 + 审核人力），边际成本近似为零；生成型是唯一**边际成本随张数线性增长**的来源。这是它与前四类最本质的差别，也是必须单独定规则的原因。

| 维度 | API / 站点 / 目录 / 上传型 | 生成型 |
|---|---|---|
| 单张边际成本 | ≈ 0（人力摊薄在批次里） | 按调用计费，每张明码计价 |
| 扩容方式 | 加采集量 → 加审核人力 | 加预算 → 机器产出 |
| 内容稳定性 | 同一条目幂等，重跑不产生新内容 | 同 prompt 不同 seed 产出不同，**天然无限，无法靠指纹去重** |
| 主要失败模式 | 网络中断、反爬、结构变更 | 内容越界、构图不可用、风格漂移 |

三条使用原则：

1. **按需生成，不做批量铺库**。图库基底用 CC0 打满（固定成本已沉没），生成只补「用户搜不到」的长尾。触发判据是**搜索无结果率与空结果跳出率**，不是图库总张数——后者会诱使无节制扩充，而边际成本全部落在生成上。
2. **一次生成、多次派生**。同一主题只调一次，产出 1 张原图 → 派生 4 个尺寸 → 裁 2 种比例。若为择优对同一主题跑 20 次，单张实际成本即为 20 倍；这种做法必须在 `provenance` 中如实记录（`attempt_count`），并在预算上显式承认，不能混进「1 张」的账。
3. **预算闸门前置于适配器**。`generate` 必须带日/月调用上限与计数（复用配额机制，落 Redis），超限降级为「仅服务已有库」。目的不是防恶意，是防某个批量任务单次把月度额度跑空。

**配比算式**（用于决定「补 CC0 还是补生成」，只需三个变量）：

```
a = 单张审核成本        c = 单张生成成本
r = CC0 有效供给率（实测 0.22，见 3.4）
```

补充 N 张可用壁纸：

- 走 CC0：需采集 N / r 张，审核 N / r 张，成本 = a × N / r
- 走生成：需调用 N 次，审核 N 张，成本 = c × N

临界条件为 **c < a / r**，即生成单价低于「审核一张 CC0 的成本 ÷ 有效供给率」时，生成在主路径上更经济。注意 r 越小，生成的相对优势越大——这正是 22% 可用率带来的直接推论。

**但这只是经济性，不是选型结论。** CC0 提供的是「真迹」属性（博物馆藏品的原件身份，可支撑「艺术馆壁纸」定位与叙事），生成提供的是「风格可控」（可按关键词、色调、构图定向产出）。两者是配比关系，不是替代关系，不要用上面那个不等式去论证砍掉 CC0。

> 具体单价不作预设：生成计价随模型、分辨率、批量与厂商政策变动，审核单价取决于自建模型还是调用云服务。上式用于结构判断，取值应在阶段 0 用真实报价填入。

---

## 七、技术选型


### 7.1 主方案

| 层 | 选型 | 理由 |
|---|---|---|
| 业务 API | **Spring Boot 3（Java 17+）** | 订单/订阅/权限生态最成熟；团队熟悉则出活最快 |
| 图像 Worker | **Node + Sharp**（或 vips CLI） | 避开 Java 图片处理短板，吞吐与内存更优 |
| 管理端 | **React + Ant Design Pro** | 中后台事实标准，表格/表单/权限/图表齐全 |
| PC 用户端 | **React + Vite**（需 SEO 再上 Next.js） | 壁纸站不依赖搜索收录，SPA 更轻 |
| 安卓 | **Flutter** | 图片流与手势体验优于 RN，是留存关键 |
| 数据 | PostgreSQL + Redis + 对象存储/CDN | — |
| 接口契约 | **OpenAPI → 生成 TS 类型** | 保证前后端不脱节 |

### 7.2 与备选方案对比

| 维度 | Java（主方案） | NestJS 全栈（备选） |
|---|---|---|
| 订单/支付/订阅对账 | **强**：Spring 事务、幂等、对账生态成熟 | 可做，金融场景成熟方案少 |
| 定时采集与批处理 | **强**：Spring Batch / Quartz | 需自建 BullMQ + cron |
| 权限与安全 | **强**：Spring Security 现成模型 | 需自建 guard |
| 开发速度（同等熟练度） | 偏慢，样板代码多 | 快 |
| 图片处理 | 弱（可外置 worker 规避） | **强**：Sharp 原生 |
| 前后端语言统一 | 分裂（Java + TS） | **统一** |
| 招人与长期维护（国内） | **人才池最大** | 中等 |

**选型原则**：团队熟练度优先于理论最优。壁纸应用是「CRUD + 内容分发 + 订单订阅」，不涉及高并发实时计算，Java 完全胜任且更稳。若团队 Java 更熟，用它比追 TS 统一更快出活；若为全新小团队且希望一套语言贯通，NestJS 更省沟通成本。

### 7.3 React 工程纪律（决定能否长期演进）

React 是 UI 库，不负责架构。系统能否持续扩展，取决于以下四条，与框架本身关系不大：

1. **接口契约**：从 Java 端 OpenAPI 生成 TS 类型，前端不手写 interface。做到，后端改字段前端立刻编译报错；做不到，规模一大必乱。**这是最关键的一条。**
2. **按业务域分目录**（content / account / order / admin），不按技术层分（components / hooks / utils）。
3. **状态管理分治**：服务端数据用 TanStack Query（缓存、失效、重试），全局 store 只放 UI 状态（主题、侧栏折叠）。
4. **组件与样式规范**：管理端直接用 Ant Design Pro；PC 端先定 design token 与基础组件，避免每人一套写法。

分端评估：管理端是中后台，React 生态最成熟，规模不是问题；PC 端的技术点在虚拟列表（TanStack Virtual）、图片懒加载与内存回收，属工程细节而非框架缺陷——**真正的坑是图片内存，不是 React**。

### 7.4 关键技术点

1. **图片来源**：只接四类底座（见第一部第三章）。**不接入** Unsplash / Pexels / Pixabay 做二次分发。
2. **许可快照**：`license`、`license_url`、`source_page`、`fetched_at` 四字段入库即固化，不可编辑。这是合规自证的唯一凭据。
3. **多尺寸派生**：`thumb 400w` / `medium 1080w` / `large 2560w` / `original`，统一转 WebP（原图保留 JPEG/PNG），AVIF 可选。
4. **素材加工管线**：博物馆扫描件普遍带画框/装裱边缘、色温偏黄、比例不合手机（9:19.5）。需主体检测 + 智能裁切 + 去边框 + 调色 + 超分，约 2–3 周开发量。**这是「博物馆级壁纸」概念的成立前提，也是壁垒。** 实测补充（见 3.4）：竖版/近方形素材裁切几乎无损，横版与方形素材必须走「模糊填充」，观感明显打折——因此选材阶段的比例过滤比加工算法更影响成品质量。
5. **防盗链**：CDN 签名 URL（有效期 10 分钟）+ Referer 白名单。
6. **配额**：Redis 键 `quota:{date}:{device_id}`，TTL 至当日 24:00；叠加 IP 与账号维度防改包绕过。**配额判定只在服务端，客户端只读展示。**
7. **支付（阶段 5 启用，首版不实现）**：国内商店渠道需支付资质与企业主体（应用宝对含付费功能的个人开发者要求纸质软著）；Google Play Billing 抽成 15%–30%，仅适用于海外版本。**订阅制优先于买断**，与图凌、Zedge 一致。

### 7.5 五处易返工的实现约束

以下五项都是「不提前处理就会推翻重做」的细节，已分别落入对应阶段任务。

1. **队列用 Redis Streams，不用 List**。List 无 ACK，worker 崩溃即丢任务且无法重投。采用 `XADD` + 消费组 `XREADGROUP` + `XACK`，配合 `XPENDING` 做超时任务重领。若后续换 MQ，接口层保持 `publish/consume/ack` 三方法即可平滑切换。
2. **本地与 OSS 的签名语义必须从第一天一致**。本地存储没有原生签名机制，若客户端直接依赖「OSS 签名 URL」这种形式，切换时下载链路要重写。统一为「服务端返回有时效的可访问 URL」：本地用 `/files/{key}?exp=&sig=` + HMAC 校验，OSS 用厂商签名。切 OSS 时另需调通 CDN 的 URL 鉴权（主/备 Key），它与 OSS 自身签名是两套机制，易配成「源站能取、CDN 拒绝」，预留半天验证。详见 7.7。
3. **Flutter「设壁纸」必须写原生代码，且放到阶段 2 最后**。`WallpaperManager` 需通过 MethodChannel 调用；「分别设桌面/锁屏」在 Android 7+ 行为不一致，部分国产 ROM 不支持锁屏设置。首个迭代先用系统分享兜底，把设壁纸作为收尾项，避免阻塞主流程。
4. **CLIP 打标结果必须收敛到受控枚举**。用英文 CLIP 得到英文标签后，不要自由翻译——建一张「英文标签 → 中文分类」的映射表（50–80 条），把自动打标收敛到分类树内。否则标签会演化成大量语义漂移的词，检索与运营都不可用。
5. **Spring Boot 4.x 的依赖矩阵要在第一天验证**。4.0 基于 Spring Framework 7 / Jakarta EE 11 / Servlet 6.1，第三方 starter（MyBatis、Flyway、JWT 库、对象存储 SDK）的适配进度不一。开工第一件事是跑通最小依赖集并锁定版本，不允许在项目中期才发现某库不支持 4.x 再回退到 3.5。
   **2026-12-14 已验证**：Spring Boot **4.2.0**（当前 release）+ **JDK 17.0.3.1** 编译通过，`spring-boot-starter-webmvc` / `-data-jpa` / `-validation` / `-flyway` 与 `flyway-database-postgresql` 均可解析，说明 4.x 的 Java 17 基线成立且 starter 命名已切换为 `webmvc`。Flyway 迁移语句尚未在真实库执行（本机 Docker 未启动），首次启动须复核。

---

### 7.6 JPA 使用边界

持久层选 **Spring Data JPA + Hibernate 7**（Spring Boot 4 默认组合），不使用 MyBatis。JPA 适合实体维护，**不适合承载检索主路径**，两者必须分开。

| 场景 | 做法 |
|---|---|
| 实体 CRUD、账号、收藏、订单、会员 | JPA Repository 派生查询，正常使用 |
| 图库列表与检索（多标签 + 色系 + 分辨率 + 排序） | `@Query(nativeQuery = true)` + DTO projection，SQL 手写并配单测 |
| 关联加载 | `@EntityGraph` 或 projection；`cms_image_tags`、`cms_favorites` 一律懒加载 + 批量取，禁止 N+1 |
| 批量入库（5000 张） | `saveAll` + 每 200 条 `flush()`/`clear()`，并开启 `hibernate.jdbc.batch_size`；否则一级缓存撑爆内存 |
| 深分页 | 游标分页 `WHERE id < :lastId ORDER BY id DESC`，不用 `OFFSET`（页码越大越慢） |
| `rights_flags` JSONB | `@JdbcTypeCode(SqlTypes.JSON)` 映射为 Map 或 record，以只读为主 |
| 统计与聚合 | native query + 单独 DTO，不走实体加载 |

一条纪律：**检索 SQL 写进 `@Query(nativeQuery = true)` 并配单测**，不要用方法名派生查询去猜 Hibernate 最终生成什么 SQL。壁纸应用的检索条件组合多（标签交集、色系、比例、授权位），派生查询在这种场景下生成的 SQL 不可预测，排查成本高于手写。

### 7.7 存储抽象与切换条件

首版用本地磁盘，上线前切 OSS/COS。两者从第一天起必须走同一接口，否则切换等于重写下载链路。

```
interface StorageService {
  put(key, bytes, contentType)
  signedUrl(key, ttlSeconds) -> String
  delete(key)
  exists(key)
}
```

| 关注点 | 本地实现 | OSS 实现 |
|---|---|---|
| 签名 | 无原生机制，用 `/files/{key}?exp=&sig=`（HMAC-SHA256）由服务端校验 | 厂商生成带 Expires/Signature 的 URL |
| 对外语义 | 服务端统一返回「有时效的可访问 URL」，客户端不感知差异 | 同左 |
| CDN | 无（内测可用 Nginx 反代 + 缓存） | 接入 CDN + URL 鉴权 |
| 目录/key | `images/{source}/{imageId}/{variant}.webp` | 同 key 结构，不重新组织 |

**两条必须提前定死的规则**：

1. **数据库只存 object key，不存 URL**。URL 由 `signedUrl()` 现算——这条做错，切 OSS 时要刷全表并改客户端。
2. **写一个 `storage-migrate` 命令**：遍历本地文件 → 上传 → 校验哈希 → 更新 `image_files.storage_provider`。不要手工传文件、不要在两处留副本。

**切换触发条件**（任一满足即切，不靠预估）：

- 出网带宽持续超过 20 Mbps
- 月出网流量超过 500 GB
- 单机磁盘使用率超过 70%
- 开始对外推广（单机带宽无法承压）

前三条说明本地存储已成为瓶颈，第四条说明不能再拿单机扛流量。切换本身只需改配置 + 跑迁移命令，前提是上述两条规则没被破坏。

---

### 7.8 浏览特效复用（参考项目 `E:/_projects/other/images`）

参考项目为 Koa + jQuery + 原生 DOM 的静态特效集，共 11 个页面（瀑布流、照片墙、3D 立方体、3D 旋转、翻书、花样裁剪、特效轮换、滚动等）。

**结论：视觉参数与 CSS 可复用，JavaScript 逻辑不可直接复用。**

原因：其实现基于 `document.querySelector`、`document.createElement`、`$.get` 直接操作 DOM。React 下直接操作 DOM 会与虚拟 DOM 冲突（重渲染时清空外部插入的节点）；jQuery AJAX 应由 TanStack Query 替代；`imagesloaded` 的职责由 `onLoad` + 骨架屏承担。

| 特效（源文件） | 复用方式 | 复用率 | 目标场景 |
|---|---|---|---|
| 瀑布流 `image-cascade` | 重写为 React 组件：CSS `columns` 或虚拟列表；列高分配算法可移植 | CSS 60% / JS 20% | **主浏览页（必备）** |
| 照片墙 `image-wall` | 网格 + hover 遮罩，基本可直译 | 80% | 分类页、专题页 |
| 特效轮换 `image-switch` | React 状态机 + 定时器替代 setInterval 操作 DOM | CSS 70% / JS 30% | 首页 Banner |
| 3D 立方体 `image-cube` | 保留 `perspective`/`rotateY`/`translateZ`，旋转逻辑改为受控状态 | CSS 75% | 专题头图 |
| 3D 旋转 `image-rotate` | 同上 | CSS 75% | 精选展示 |
| 翻书 `image-book` | 保留双层 `perspective` 与关键帧 | CSS 70% | 画册式专题 |
| 花样裁剪 `image-shape` | `clip-path` / `mask`，纯 CSS | 90% | 分类入口图形 |
| 滚动叙事 `image-roll` / `slide` | `IntersectionObserver` + CSS 过渡 | CSS 65% / JS 25% | 长页专题 |

集成交付纪律：

1. **不引入 jQuery 与 imagesloaded**，避免与 React 生态冲突。
2. 特效统一实现为 `apps/portal-web/src/features/gallery/effects/<Name>.tsx`，组件只接收 `images[]` 与 `onSelect()`，不自行请求数据。
3. 每个特效包一层 feature flag（`config/effects.ts`），**默认只开瀑布流与照片墙**，其余按需上线。
4. 性能预算：特效初始化主线程耗时 ≤ 50ms；3D 类特效用 `dynamic import()` 懒加载，不进入首屏 bundle。
5. **安卓端不做同等特效**：Flutter 只保留瀑布流 + 淡入过渡。性能与电量优先，特效是 Web 端与运营专题的差异点，不进入核心链路。

**内容素材提醒**：参考项目的示例图为 AI 生成的擦边人像，仅可参考视觉参数与动势，**不得**用作 Wallora 的演示素材、商店截图或默认内容。本项目内容底座为 CC0 艺术与天体影像，特效需按「暗色背景、大留白、低饱和」重新调参，直接套用会显得俗艳且与内容气质不符。

### 7.9 页面设计与验收方式

`web-design-guidelines`（vercel 的 Web Interface Guidelines，本地快照）是**审查工具而非设计生成器**：它读取规则文件，对现有 UI 代码输出 `file:line` 形式的合规问题清单，覆盖可访问性、交互反馈、表单、键盘操作、动效偏好等。

正确用法：

1. 先按下方设计基线实现页面；
2. 管理端与 PC 端每完成一个页面，跑一次该技能审查，问题清零再合并；
3. 安卓端不适用（Flutter 不走 Web 规范），改用 Material 3 检查清单。

设计基线（首版固定，避免每页各自发挥）：

| 维度 | 规范 |
|---|---|
| 布局 | PC 端 12 栅格，内容最大宽 1440px，间距基数 4px |
| 色彩 | 暗色优先（看图场景），提供亮色切换；正文对比度 ≥ 4.5:1 |
| 字体 | 系统字体栈；标题 20/16/14，正文 14，行高 1.6 |
| 图片 | `loading="lazy"` + 固定比例占位防 CLS；用骨架屏不用 spinner |
| 交互 | 所有 hover 态须有键盘等价操作；动效尊重 `prefers-reduced-motion` |
| 无障碍 | 图片必须有 `alt`（取标题与来源）；焦点可见；支持键盘翻页 |

---

### 7.10 账号鉴权与定时增量采集（阶段 1 实现约定）

**认证模型（`wallora-account` + `apps/server/web`）**

| 项 | 约定 |
|---|---|
| 令牌 | 自实现 HS256 JWT（`TokenService`，不引第三方 JWT 库），`Authorization: Bearer <accessToken>` |
| 声明 | `iss / sub / role / typ / iat / exp`；`sub=u:<userId>` 为账号、`g:<deviceFp>` 为游客；`typ=access|refresh`，refresh 不可访问业务接口 |
| 角色 | `guest`（游客 token）/ `user` / `admin`（`users.role`）；`/api/admin/**` 强制 admin：缺/无效令牌 401，非管理员 403，OPTIONS 预检放行 |
| 有效期 | access 2h、refresh 30d（仅账号）、guest 7d；配置 `wallora.auth.*`，密钥取 `WALLORA_AUTH_SECRET`（prod 拒绝占位值或 <32 位） |
| 注册登录 | 邮箱/手机号至少其一 + 密码（8–64 位，BCrypt 存储）；首版未接短信/邮件验证，仅做格式与唯一性校验；登录失败统一 401「账号或密码错误」，不区分原因 |
| 游客 | `POST /api/v1/auth/guest` 提交客户端生成的 `deviceFp`（16–64 位），upsert `sys_devices` 并签发游客 token；游客配额计数主体为 `deviceFp` |
| 刷新与注销 | `POST /api/v1/auth/refresh` 校验 refresh 且账号仍 active 后换发一对新令牌；`POST /api/v1/auth/deactivate` 软停用账号（`status=disabled`），refresh 立即失败、access 最迟 TTL 后失效 |
| 引导管理员 | 仅当设置 `WALLORA_ADMIN_EMAIL` + `WALLORA_ADMIN_PASSWORD` 且该邮箱未注册时启动创建 admin；不设默认口令，不自动提权已有普通账号 |

> 取舍：无状态 JWT 不支持单条即时撤销（踢下线）；需要即时失效时再引入 Redis 令牌版本号。首版以短 access TTL 控制窗口，注销后 refresh 立即失效。Flyway V2 增 `users.password_hash`（仅存哈希）与 `devices(user_id)` 索引。

**定时增量采集（`IngestScheduler`）**

- **参与条件**：声明式图源在 YAML 或 `sources.config` 中写 `sync` 块（`{query, limit, enabled}`；`enabled` 缺省 true，`limit` 缺省 20、上限 100）；代码 Bean 默认不参与，需要时在适配器覆盖 `syncPolicy()`；
- **调度节拍**：全局 `fixedDelay`（默认 1800s，首轮延迟 60s，`wallora.ingest.schedule.*`，可用 `WALLORA_INGEST_SCHEDULE_ENABLED` 关闭），单线程逐个图源同步执行，批次 `trigger=schedule`；
- **失败隔离**：单个图源异常只记日志并计入本轮失败数，不影响其他图源；没有任何 `sync` 图源时每轮空转；
- **幂等**：依赖管道 `(source, external_id)` 幂等——上一轮失败条目下一轮自动补采，已成功条目跳过，不重复入库；
- **边界**：不做按源分频、不做分布式锁；多实例部署需改为分布式调度或外部 cron 触发；声明式图源配置里 `sync.query` 为静态检索词，暂无按关键词轮换。

## 八、开发计划（多人团队参考，个人开发以第四章为准）

> **本章保留为多人协作时的分工参考。本项目为个人全栈开发，实际排期、范围与验收以第二部第四章「个人开发的阶段计划与首版范围」为准。**

按 **1 名后端（Java）+ 1 名前端 + 1 名兼职设计** 估算，共 16 周。若 2 人并行，可压缩至 10–11 周。

### 阶段 0：内容中台（第 1–4 周）

| 周 | 交付 | 验收标准 |
|---|---|---|
| W1 | Spring Boot 脚手架、数据库、对象存储、CI；Node worker 骨架与队列 | 接口可跑通、能写入并读取一张图 |
| W2 | **入库管道九段 + `IngestAdapter` 接口 + API 型实现两枚（Cleveland / NASA）**、许可快照、pHash 去重 | 抓取 ≥3000 张带完整许可信息的图；**同批次重跑不产生重复，中断后可续跑** |
| W3 | worker 派生管线（裁切/调色/多尺寸/WebP）、CLIP 打标、分类树 | 每张图自动产出 4 个尺寸 + ≥5 个标签 |
| W4 | 审核队列、图库管理 API、`ingest_sources` 注册表 | 人工可通过/驳回，图库可检索 |

**里程碑 M0**：图库 ≥5000 张可用内容，全部带许可快照与权限位。

### 阶段 1：安卓 MVP（第 5–9 周）

| 周 | 交付 |
|---|---|
| W5 | 登录/游客态、瀑布流、详情页 |
| W6 | 搜索与筛选、收藏、下载与配额 |
| W7 | 一键设壁纸、个人中心、下载记录 |
| W8 | 下载配额与边界测试、异常处理、隐私与权限完善；会员/支付仅保留后续接口设计，不接入支付 |
| W9 | 性能优化（预加载/内存）、内测包、上架材料准备 |

**里程碑 M1**：可安装的 APK，完成游客每日 3 张、注册用户每日 10 张的 1080p 免费下载闭环；首版不提供 2K/4K/8K 下载，不包含会员支付。

### 阶段 2：PC 端 + 管理端完善（第 10–13 周）

| 周 | 交付 |
|---|---|
| W10 | PC 端浏览、检索、大图灯箱 |
| W11 | PC 端分辨率下载、批量下载、收藏同步 |
| W12 | 管理端用户/内容/运营配置、权限与角色；订单管理延后至阶段 5 |
| W13 | 数据看板、报表导出、OpenAPI 类型生成接入 |

**里程碑 M2**：三端数据打通，同一账号收藏与下载记录跨端一致；会员状态与订单支付不纳入首版验收。

### 阶段 3：运营与增长（第 14–16 周）

| 周 | 交付 |
|---|---|
| W14 | 签到积分、每日推荐、专题编排 |
| W15 | 数据埋点、转化漏斗、A/B 位配置 |
| W16 | 内容补量（AI 生成线）、冷启动素材、发布 |

**里程碑 M3**：可投放的完整产品，具备内容生产与运营能力。

### 关键路径与风险

| 风险 | 影响 | 应对 |
|---|---|---|
| CC0 素材审美不匹配主流需求 | 用户留存低 | 首版主打"艺术/天文/极简"垂类；同步启动 AI 生成补内容 |
| 扫描件需加工才像壁纸 | 素材不可用 | 阶段 0 即建加工管线，先跑 200 张验证审美再放量 |
| Google Play 审核（内容分级、版权声明） | 上架延期 | 提前准备隐私政策、内容来源说明、分级配置 |
| 支付抽成与资质 | 收入模型变化 | 优先海外 Google Play；国内渠道后置 |
| 双语言栈人力成本 | 排期滑移 | Java 与 Node worker 边界清晰，worker 可先用脚本替代 |
| 图片存储与带宽成本 | 毛利被侵蚀 | 派生图 WebP + CDN 缓存预热 + 热门图前置到边缘 |

---

## 九、成本估算（首年，人民币）

| 项目 | 说明 | 估算 |
|---|---|---|
| 服务器 | 一台 4C8G（API + PG + Redis + Worker 同机，见 3.2） | 4,000–6,000 / 年 |
| 对象存储 + CDN | **首版本地磁盘，此项为 0**；切 OSS 后按 20GB 存储 + 1TB/月流量估算 | 0（首版）/ 5,000–8,000 / 年 |
| 域名 + ICP 备案 | 一次性 | 300–800 |
| 软件著作权 | 加急 3–7 天约 1,000–1,500；普通约 30 天、300–500 | 300–1,500（一次性） |
| 内容审核 API | 入库预筛 + 定期巡检（按 5000 张入库量） | 500–1,500 / 年 |
| AI 生成内容 | 按 500 张/月估算 | 约 3,000 / 年 |
| 设计外包 | 图标、启动页、商店素材 | 5,000 |
| 合计 | 不含人力，首版本地存储 | **约 1.3–1.8 万元/年**（切 OSS + CDN 后增加约 0.5–0.8 万元/年） |

> 注：Google Play 开发者账号（$25）属海外阶段，首版国内分发不产生该项；云厂商活动价差异大，以实际询价为准。

人力为最大成本项。个人开发虽无显性工资支出，但时间成本同样真实：按 ARPU 0.46 美元/年推算，若目标年收入 10 万元，需约 22 万 MAU 或约 1,000 名年费 99 元的付费用户。因此首版不应以收入为目标，而以验证留存与内容竞争力为目标。

---

## 十、下一步（v1.4 已定决策与剩余待办）

**已定**：

- 定位：垂类精品（艺术 / 天文 / 极简），后续按 6.4 的扩展边界延伸
- 技术栈：Spring Boot 4.x + JDK 17、React、Flutter、Node + Sharp（见 2.1）
- 首版范围：**保留 PC 用户端与管理端**，不做会员支付（见第二部第四章）
- 排期：按每周投入小时分三档，见第二部第四章

**待办（按启动顺序，前两项决定是否继续投入）**：

1. ~~审美验证~~ **已完成（2026-12-14）**：实抓 216 张 CC0 素材跑完整加工链路，三重过滤后可用率 22%，结论见 3.4。路线成立；**该数字是 API 型适配器的供给参数，通过补 `generate` 适配器即可补足，不构成架构变更**。
2. **依赖矩阵验证（约 1 天）**：Spring Boot 4.x 跑通最小依赖集（Flyway、连接池、对象存储 SDK、JWT 库），锁定版本，见 7.5 第 5 条。
3. **软著申请（约 30 天，与开发并行）**：主体框架完成即提交，勿等开发结束，见 6.3。
4. **商店资质核实（1 周内）**：华为、小米个人开发者上架材料与内容审核尺度，见 6.3 / 6.4。
5. **仓库初始化**：`E:\projects\platform\wallora`，按 2.3 目录结构落地。

> 内容合规底线：Unsplash API Guidelines 将 wallpaper applications 列为禁止形态；Pexels 禁止在壁纸平台再分发；Pixabay 禁止 standalone 分发。三者均不可作为本应用的内容源。

---

## 附录 A：三个常见合规误区

**误区一：改成「免费使用 + VIP 去广告」就能绕开限制。**

不能。三家的禁止条款在「分发」层面，不在「收费」层面。Pexels 用 "redistribute **or** sell"、Pixabay 用 "sell **or** distribute"，均为并列独立条件，再分发本身即违规；Unsplash API 限制的是应用形态（wallpaper applications），与是否收费无关。商业模式的调整不改变构成要件。

**误区二：这三家图库「禁止商用」。**

错。三家均允许商用，禁止的是再分发 / 建库 / 原样转售。区分标准是「图片是产品的组成部件，还是产品的标的物」——壁纸 App 属于后者，故落入禁止范围。

**误区三：只放缩略图、跳转原站下载、不托管原图即可规避。**

不可靠。Unsplash API Guidelines 约束的是应用形态而非托管方式，纯客户端形态（如 Resplash）同样受限。

**附带风险**：广告变现会形成持续、可举证的获利记录，在侵权纠纷中构成明确的损害赔偿计算依据，风险高于一次性收费。

**结论**：商业模式可自由设计，内容权利不可协商。

---

## 附录 B：CC0 源的两个易漏细节

1. **CC0 只解决著作权**，不解决肖像权、商标权与文物原属地权利。含人物的现代摄影作品即便著作权开放，商用仍可能触碰肖像权；NASA 徽标受专门法规保护。采集规则（3.3）已对此设过滤条件。
2. **「可再分发」不等于「无需标注」**。法律层面 CC0 不强制署名，但机构有使用请求（如 The Met 建议注明来源），且平台侧保留来源标注是下架通道与用户信任的基础。建议在产品内固定展示 `source` 与 `license` 字段。

---

> 历史版本的完整变更记录已移至 [CHANGELOG.md](../CHANGELOG.md)（仅保留里程碑）。

# v1.2 实施补充：个人开发、国内首发与海外扩展

> 本部分用于把前文产品和技术设计落到可执行的个人开发计划。技术主线不变：Spring Boot 业务 API、React 管理端与 PC Web、Flutter Android、Node + Sharp 图像 Worker、PostgreSQL + Redis + 对象存储/CDN。

---

# 第二部 · v1.2 实施补充（章节编号独立）

> 本部为 v1.2 追加的实施细则，章节号从「一」重新起算，与第一部（一～十章）并存，因此本文存在两组同号章节，不是笔误。
>
> **引用约定**：写「第二部第四章」指个人开发排期与首版范围（本文的排期结论以此为准）；写「第一部第八章」指多人团队 16 周参考排期；带小数编号（如 6.2、7.7）一律指第一部。

## 一、项目实际约束与决策

| 项目 | 当前决策 | 对方案的影响 |
|---|---|---|
| 开发方式 | 个人全栈、自研自运营 | 控制首版范围，优先完成可用闭环，不按多人并行排期 |
| 开发环境 | Windows PC + VS Code | 本地使用 Docker Desktop/WSL2 运行依赖服务 |
| 客户端顺序 | Android APK 优先，PC Web 随后 | 先验证移动端浏览、下载和设壁纸体验 |
| 服务地域 | 中国大陆先上线，后续支持海外 | 首发先单地域部署，资源地址和授权模型预留区域能力 |
| 部署方式 | 一台服务器起步，业务增长后扩容 | 首版 Docker Compose，不上 Kubernetes、不拆微服务 |
| 核心风险 | 图片来源与再分发授权 | 先做素材合法性和视觉效果验证，再批量采集与商业化 |

**架构原则**：可以为未来扩展预留接口和数据字段，但首版不提前建设多地域、多活、复杂推荐、创作者结算等系统。扩展性应来自清晰的数据模型和服务边界，而不是首发就引入复杂基础设施。

## 二、首版技术落地细化

### 2.1 技术栈确认

| 模块 | 最终选型 | 约束与说明 |
|---|---|---|
| 业务 API | **Spring Boot 4.x 最新稳定版 + JDK 17** | 统一鉴权、业务规则、配额、内容和管理 API；订单/支付留待阶段 5。依据：Spring Boot 4.0（2025-11 发布）官方要求「Java 17 or later」，保留 Java 17 兼容基线，基于 Spring Framework 7 / Jakarta EE 11 / Servlet 6.1，故 JDK 17 可用。3.5.x 已于 2026-06-30 停止 OSS 支持，新项目不宜从 3.5 起步；4.x 风险集中在第三方依赖适配，见 7.5 第 5 条 |
| 构建 | Maven Wrapper | 将 Maven 版本固定在仓库内，减少本机环境差异 |
| 管理端 | React + Ant Design Pro | 只承载管理业务，不和 PC 用户端混成一套复杂前端 |
| PC 用户端 | React + Vite | 首版以应用体验为主；如后续需要 SEO，再单独评估 SSR |
| Android | Flutter | 首发输出可安装 APK；正式商店分发按各商店要求准备 |
| 图像处理 | Node.js + Sharp/libvips | 作为独立 Worker 进程运行，避免阻塞 Java API |
| 数据库 | PostgreSQL + **Spring Data JPA / Hibernate 7** | 业务元数据、账号、收藏、下载记录、订单。实体维护与简单查询走 JPA；图库检索主路径必须用 native query + DTO projection，边界见 7.6 |
| 缓存/队列 | Redis | 配额计数、缓存、任务队列。队列**使用 Redis Streams + 消费组**（非 List），保证 ACK 与重投；后续换 MQ 时只改发布/消费/确认三方法 |
| 文件存储 | **首版本地磁盘**，预留 OSS/COS 切换 | 通过 `StorageService` 抽象隔离；数据库只存 object key，不存 URL。切换条件与迁移方式见 7.7 |
| 代码生成 | **Lombok 1.18.48 + MapStruct 1.6.3** | Lombok 消除 getter/构造器/日志样板（实体只用 @Getter，不开放 setter）；MapStruct 负责跨模型映射（NormalizedItem → ImageDraft），映射规则集中在 mapper 接口；注解处理器通过 maven-compiler-plugin `annotationProcessorPaths` 显式声明，顺序为 Lombok → binding → MapStruct |
| 接口契约 | OpenAPI | Java 端维护契约；Web 端生成 TypeScript 类型；Flutter 端仅生成 Dart model，API client 手写薄封装 |
| 部署 | Docker Compose + Caddy 或 Nginx（二选一） | 单机起步，统一 HTTPS 入口 |

### 2.2 Windows 开发环境

建议安装以下工具：

| 工具 | 用途 |
|---|---|
| VS Code | 主开发 IDE |
| JDK 21 LTS | Spring Boot 开发与运行 |
| Maven Wrapper | Java 项目构建 |
| Node.js LTS | React 工具链与图像 Worker |
| pnpm | Web 与 Worker 包管理 |
| Flutter stable | Android 客户端开发 |
| Android Studio / Android SDK | 模拟器、SDK、Gradle 和 APK 构建 |
| Git | 版本管理 |
| Docker Desktop（WSL2 后端） | 本地 PostgreSQL、Redis 等依赖 |
| DBeaver（可选） | 数据库可视化管理 |

Windows 建议启用 WSL2，并让 Docker Desktop 使用 WSL2 后端。Java、Node、Flutter 的版本应写入项目说明并固定；不要因为本机升级而无意改变生产构建环境。

### 2.3 推荐目录结构

```text
wallora/                          # 根 POM：com.cycads.app:wallora:1.0.0-SNAPSHOT
├─ apps/                          # 可独立构建、独立部署的应用
│  ├─ server/                     # Spring Boot 启动装配：配置、接口、Flyway 迁移
│  │  └─ src/main/
│  │     ├─ java/com/cycads/app/wallora/   # 启动类、Controller、全局异常
│  │     └─ resources/            # application.yml、db/migration/
│  ├─ admin-web/                  # 后台管理端 React + Ant Design Pro
│  ├─ portal-web/                 # PC 用户端 React + Vite
│  └─ mobile/                     # 安卓端 Flutter
├─ modules/                       # 后端业务模块，一个模块一个限界上下文
│  ├─ wallora-common/             # ApiResponse、ErrorCode、BusinessException
│  ├─ wallora-storage/            # StorageService + 本地实现（预留 oss）
│  ├─ wallora-account/            # 用户、设备
│  ├─ wallora-content/            # 图片、分类、标签、专题
│  ├─ wallora-ingest/             # spi / model / config / adapter.{api,site,directory} / support
│  ├─ wallora-pipeline/           # 入库编排：九段管道、批次/条目状态机、落库
│  └─ wallora-quota/              # 配额与权益判定
├─ contracts/                     # OpenAPI 文档、类型生成配置
├─ deploy/
│  ├─ compose/                    # PG + Redis 本地编排
│  ├─ proxy/                      # Caddy 或 Nginx
│  └─ scripts/                    # 发布、备份、恢复
├─ data/                          # 首版本地图片存储，不入 Git
├─ docs/                          # 方案、api、database、operations、architecture(ADR)
└─ tools/                         # 一次性验证脚本，不参与构建
```

`apps/` 与 `modules/` 的划分是硬边界，不是目录习惯：`apps/*` 只做装配与展示，`modules/*` 承载业务规则。
因此 `apps/server` 里不应出现业务判断（如配额计算、授权校验），这些一律在对应 module 内。

图片原文件、密钥、生产配置、数据库备份不得提交到 Git。


### 2.4 工程纪律

1. **数据库迁移**：使用 Flyway 或 Liquibase（二选一），所有表结构变更进入版本控制；生产环境禁止手工改表。
2. **接口契约**：以 Spring Boot 输出的 OpenAPI 为准。Web 端生成 TypeScript 类型；Flutter 端使用 openapi-generator 仅生成 Dart model，网络 client 不做全量代码生成，手写一层薄封装统一处理鉴权、重试、超时和错误码映射。不要在多个客户端手工维护互相漂移的 DTO。
3. **统一响应**：统一分页、错误码、时间格式和字段命名；列表接口限制最大 page size。
4. **服务端授权**：下载额度与管理权限必须由服务端判断；会员权益在阶段 5 正式启用后，同样必须由服务端判断，客户端只负责展示状态。
5. **文件校验**：校验真实文件类型、文件大小、像素尺寸和解码结果；不能只信任扩展名或请求头 MIME。
6. **首版下载规则**：游客每日最多下载 3 张，注册用户每日最多下载 10 张；两类用户均只能下载 1080p。配额由服务端按账号、设备与 IP 等维度综合校验，客户端不得自行判定或绕过；首版不提供 2K/4K/8K 下载入口。
7. **密钥管理**：数据库密码、对象存储密钥、签名密钥通过环境变量/部署密钥注入，不写入代码和 APK。
8. **日志规范**：不记录密码、完整 Token、支付敏感信息；为采集、处理、下载、审核和管理员操作保留必要审计信息。
9. **自动化测试**：至少覆盖授权判断、游客/注册用户下载配额、签名 URL、图片处理失败重试；订单幂等在阶段 5 启用支付后纳入测试。
10. **持久层边界**：JPA 只承担实体维护与简单查询；图库列表、检索、统计一律写成 `@Query(nativeQuery = true)` + DTO projection，并配单测。禁止用方法名派生查询去承载多条件检索（生成的 SQL 不可控），详见 7.6。
11. **存储抽象**：所有文件读写只经过 `StorageService`，业务代码不得直接调用 OSS SDK 或操作本地路径；数据库只存 object key，URL 一律现算，详见 7.7。
12. **方法长度**：单个方法原则上不超过 50 行，超长即拆分为私有步骤方法或独立协作者，不靠注释分段。已按此重构 `SiteAdapter.discover`、`IngestPipeline.process`、`Image.create`。
13. **Lombok 使用边界**：JPA 实体只用 `@Getter` + `@NoArgsConstructor(access = PROTECTED)`，**不开放 setter**（状态迁移只能走领域方法，防止绕过规则）；依赖注入用 `@RequiredArgsConstructor`；日志用 `@Slf4j`；record / DTO 用 `@Builder`。禁止在实体上使用 `@Data` / `@Setter`。
14. **MapStruct 映射**：跨模型拷贝（`NormalizedItem` → `ImageDraft`、权限位 Map、provenance 解析、快照）统一由 `ImageDraftMapper` 生成，不在业务方法里逐字段手工赋值；新增字段时先改 mapper 并补 mapper 单测。
15. **模块依赖方向（强制）**：`apps/server → pipeline → {ingest, content, storage, account, quota} → common`。业务模块之间互不依赖；`ingest` 不得依赖 content/account/quota/storage；下层模块不得反向依赖 `pipeline`。由 `ModuleBoundaryTest` 的 7 条 ArchUnit 规则在构建期拦截。

## 三、首发架构与单机部署

### 3.1 首发部署拓扑

```text
Android APK / PC Browser / Admin Browser
                 |
               HTTPS
                 |
          Caddy / Nginx
                 |
          Spring Boot API
           /     |      \
          /      |       \
   PostgreSQL   Redis   Image Worker
                           |
          本地磁盘 data/（上线前切 OSS/COS + CDN）
```

首版 API、PostgreSQL、Redis、Worker 和反向代理可以部署在同一台 Linux 云服务器上。图像文件存储在 OSS/COS，避免占用应用服务器磁盘。Worker 设置并发上限，避免大图处理挤占 API 和数据库资源。

### 3.2 服务器规格建议

- 正式小规模首发建议从 **4 vCPU / 8 GB RAM** 起步；若只是内测，可先用较低规格。
- 系统盘建议 80–100 GB，主要用于系统、容器镜像、日志、临时处理文件和数据库。
- PostgreSQL 与 Redis 仅允许内网/容器网络访问，不开放公网端口。
- 对外只开放 80/443；SSH 限制管理员 IP，优先使用密钥登录。
- 对象存储和 CDN 单独计费，先设置流量、存储和请求费用告警。

当 CPU/内存长期高位、Worker 队列积压、数据库 I/O 成为瓶颈或 CDN 流量费用显著增长时，再拆分 Worker 或数据库。不要为了架构形式一开始就买多台服务器。

### 3.3 发布流程

1. 本地构建并通过单元测试、接口测试。
2. 生成带版本号的 Docker 镜像或构建产物。
3. 发布前备份数据库。
4. 执行生产数据库迁移（使用生产迁移命令，不使用开发环境迁移命令）。
5. 更新服务并检查健康状态。
6. 冒烟测试登录/游客态、图片列表、详情、下载、收藏、管理端登录和 Worker 任务。
7. 出现故障时回滚应用版本；数据库回滚须按迁移方案执行，不能假设所有 DDL 都能自动逆转。

### 3.4 备份与监控

- PostgreSQL 每日备份，备份文件放在服务器之外；建议保留每日 7 份、每周 4 份。
- 定期执行恢复演练，确认备份文件真实可用。
- 对象存储中的原图、派生图和授权证据也要纳入备份/版本策略。**首版使用本地磁盘时，`data/images/` 必须进备份范围**，且与数据库备份同一节奏；磁盘使用率纳入监控。
- 监控 CPU、内存、磁盘、数据库连接、HTTP 5xx、接口延迟、Worker 队列长度和 CDN 流量。
- 对云资源设置账单告警，尤其关注图片 CDN 出网流量。

## 四、个人开发的阶段计划与首版范围

第一部第八章的 16 周排期按多人团队估算，不适用于个人全栈开发。本章按**个人全栈、保留 PC 用户端与管理端**的范围重估：

| 投入假设 | 预计日历周期 | 说明 |
|---|---|---|
| 业余，约 20–25 小时/周 | **32–40 周**（约 8–10 个月） | 含 Flutter 从零上手与安卓原生改造的缓冲 |
| 半职，约 30 小时/周 | 26–32 周 | 需压缩阶段 3 的运营类功能 |
| 全职，约 40 小时/周 | 20–26 周 | 阶段 1 与阶段 2 可部分并行 |

排期采用**里程碑驱动**而非固定日历：每个阶段以验收标准为完成判据，不因到期而降低标准。若某阶段超期超过 30%，优先砍阶段 3 的运营功能（签到、积分、A/B、数据看板），不砍阶段 0 的内容合规与阶段 4 的上线前置项。

| 阶段 | 主要工作 | 验收标准 |
|---|---|---|
| 阶段 0：环境与样张验证 | Windows 工具链、Spring Boot 骨架、数据库、Redis、OpenAPI、Sharp Worker；人工验证 200–300 张素材 | 一张图片能完成来源登记、授权检查、处理、审核和展示 |
| 阶段 1：内容管理 | 管理端图库、来源、采集任务、审核、分类标签、上下架 | 管理员能独立维护内容；发布图片均有完整授权证据 |
| 阶段 2：安卓 MVP | Flutter 浏览、分类、详情、搜索、收藏、下载、设壁纸 | APK 可安装，核心浏览和下载流程稳定 |
| 阶段 3：PC Web | React + Vite 浏览、搜索、详情、下载、账号同步 | PC 与 Android 使用同一 API 和内容数据 |
| 阶段 4：生产上线 | 单机部署、HTTPS、对象存储/CDN、备份、监控、备案与隐私检查 | 可恢复、可观测、可回滚，满足上线前置要求 |
| 阶段 5：商业化与海外 | 会员/订单/支付、广告、海外 CDN/存储、区域授权判断 | 资质、支付、内容授权和目标市场要求核实后再启用 |

**首版必须有**：合法内容来源与证据留存、图片审核、图片多尺寸处理（可生成并存储其他规格，但首版下载接口只开放 1080p）、分类/标签、基础搜索、Android 浏览/下载/收藏/设壁纸、管理端、服务端配额、签名下载、日志与备份。下载配额统一为游客每日 3 张、注册用户每日 10 张，均仅限 1080p。

**首版暂缓**：会员支付、订单与会员权益、广告、积分商城、UGC 投稿、创作者分成、评论社区、动态壁纸、多地域多活、微服务/Kubernetes、复杂推荐系统。订单与会员相关功能在功能清单中统一标记为 P2，并明确归入阶段 5；首版不开放 4K 下载，也不以会员身份解锁更高分辨率。暂缓是为了降低首版风险，不代表永久取消。

## 五、内容授权与版权风控的补充要求

图片版权是本项目的首要业务风险，不能只把许可名称存入数据库。每张图片应形成可追溯证据链：

- 来源机构、原始 URL、来源页面、采集时间；
- 许可名称、许可 URL、许可页面/API 关键字段快照；
- 作者/权利人、署名要求、商业使用、再分发、修改权限；
- 地域限制、渠道限制、授权期限和到期时间；
- 原始文件哈希、处理后文件哈希、处理规格与处理时间；
- 审核人、审核结论、上下架记录和投诉处理记录。

### 5.1 授权判断不能只看“CC0”或“可商用”

1. **再分发是壁纸平台的核心权限**：允许个人下载或允许商业使用，不必然代表允许平台将图片作为图库内容持续分发。
2. **CC0 不等于没有其他权利**：肖像、商标、隐私、第三方素材和特定文化/文物相关权利仍需单独审查。
3. **AI 生成不等于自动拥有所有权利**：保存模型/服务商、生成时间、服务条款版本、提示词版本和人工编辑记录；检查模型输出是否涉及受保护角色、商标或明显模仿特定创作者。
4. **商业采购授权按合同执行**：地域、渠道、期限、可修改范围和分发形式都要写入 `rights_flags`，并在下载/展示时执行判断。
5. **证据字段不可被静默覆盖**：许可变化采用追加版本/快照记录；发生下架时能查明当时依据的授权版本。

### 5.2 下架与投诉流程

1. 提供版权投诉入口，要求投诉方提供权利证明、图片链接和联系方式。
2. 收到可信投诉后先限制争议素材公开访问，保留日志和证据。
3. 核对来源许可、上传授权和采购合同；必要时联系来源方或权利人。
4. 记录处理结论、时间、操作人和通知结果。
5. 对确认无权继续分发的素材，停止公开分发并清理 CDN 缓存；保留必要的合规审计记录。
6. 对 UGC 投稿必须有明确授权协议、内容审核和侵权处理机制；首版建议先不开放 UGC。

## 六、中国大陆上线合规检查

技术部署完成不等于可以直接面向公众运营。上线前应根据服务器地域、网站/APP 服务形态、经营主体和商业模式核实具体要求。

### 6.1 网站与 APP

- 中国大陆服务器对外提供网站服务，按规定核实并办理 ICP 备案；不要将未完成备案的服务作为正式公众网站开放。
- Android APP 按工信部 APP 备案要求核实办理流程和材料。APP 备案与应用商店上架审核不是一回事，不能互相替代。
- 准备隐私政策、用户协议、个人信息收集清单、第三方 SDK 清单、账号注销和投诉渠道。
- 只收集实现功能所必需的个人信息；游客设备标识、IP、下载记录等也应纳入隐私告知和保存期限管理。
- 准备内容分级、版权说明、举报/投诉入口和素材下架流程。

备案入口及要求可能更新，办理前以工信部和属地通信管理部门的最新要求为准：
- 工信部 ICP 备案系统：https://beian.miit.gov.cn/
- 工信部官网：https://www.miit.gov.cn/

### 6.2 免费 MVP 与商业化

首版建议先验证免费浏览、搜索、收藏和下载体验。不要在尚未确认经营主体、许可要求和支付渠道资质时，直接开启会员、广告或其他收费服务。

### 6.3 应用商店资质：软著是硬门槛（风险判定结论）

**判定：可控，不是阻断性风险，但必须前置启动。**

事实依据（2026-12 核实）：

- 华为、小米、OPPO、vivo、腾讯应用宝均将《计算机软件著作权登记证书》列为上架前置材料，**个人开发者同样适用**，不存在豁免通道。
- 小米将其列为「一票否决」项，缺件 30 日内未补即下架；应用宝对含付费（会员/支付）功能的商用 App 要求国家版权中心出具的纸质软著；360、百度等在 App 备案环节要求录入软著登记编号。
- 软著普通申请约 30 天，加急 3–7 天，费用约 300–1500 元；登记人须与开发者账号实名一致。

处置：

1. **阶段 0 即提交软著申请**——主体框架完成后即可申请，不必等开发全部结束，否则阶段 4 会白等一个月。
2. 首版为免费非经营，个人主体 + 软著 + App 备案可完成上架；**开通会员属商业化变更**，须在阶段 5 前重新评估主体（企业）与资质，不要在个人账号上直接开付费。
3. 并行验证目标商店要求：优先华为（权限管控最严，通过后其他家更顺）与小米（审核最快，1–2 个工作日出结果）。
4. 兜底路径：若商店审核长期受阻，先以官网 APK 自分发验证产品与留存，再回头解决资质。此路径不影响技术开发，只影响增长。

### 6.4 内容安全：艺术品裸露的审核尺度（风险判定结论）

**判定：真实存在，可控，但有内容量代价，且影响 App 分类策略。**

古典艺术是 The Met 等馆藏的主体，其中裸体雕塑与人体绘画占比不低。国内应用商店内容审核通常不接受「这是艺术品」的申辩，壁纸/图片类目尤其严格。

处置：

1. 采集入库前强制过机器审核（见 3.3 第 6 条），按商店尺度而非美术馆尺度判定，预期可裁减 20%–35% 素材。
2. 品类与文案避免纯「壁纸」定位，向「艺术图库 / 文化视觉」靠，审核尺度相对宽松；但不得以此规避实质内容问题。
3. 首版不接受任何用户上传，避免审核责任与内容风险叠加。
4. 上线前用实际素材做一次「预审模拟」：把 100 张边界样张提交目标商店咨询或对照审核规范自查，比上线后被下架的成本低得多。

## 七、海外扩展设计

海外支持作为第二阶段，不要求首发就部署多地域服务：

1. **内容与授权**：`rights_flags.territory`、`expires_at`、`channel_limit` 必须参与分发判断；技术可访问不代表授权允许分发。
2. **对象存储**：后续增加海外 Bucket 或区域副本；数据库保存 object key，不写死永久 URL。
3. **CDN**：按访问地区选择 CDN/资源域名；先做缓存策略和流量成本测算。
4. **API 服务**：先测量海外访问大陆 API 的延迟，再决定是否增加海外 API 节点；不要提前做多活。
5. **隐私与数据**：根据目标市场评估隐私政策、用户删除请求、第三方 SDK 和数据跨境要求。
6. **支付**：按地区接入对应应用商店支付或合规支付渠道，服务端统一管理订单、订阅状态、退款和对账。

## 八、费用与扩容原则

原第九章按“两台 2C4G 服务器 + 固定 1TB/月 CDN 流量”估算，属于特定假设，不应视为个人首发的固定成本。个人项目建议按以下项目逐项询价：

| 成本项 | 首发处理方式 | 主要成本变量 |
|---|---|---|
| 云服务器 | 一台 4C8G 起步，内测可更低 | 地域、活动、带宽、磁盘 |
| 对象存储 | OSS/COS 选一家 | 存储容量、请求次数、下载流量 |
| CDN | 图片资源启用 CDN | 出网流量、请求数、回源 |
| 域名与备案 | 按实际注册和办理要求 | 域名价格及可能的配套服务 |
| AI 生成 | 小批量试产 | 模型、尺寸、生成数量 |
| 备份与监控 | 首发即启用基础方案 | 备份容量、保留周期、监控服务 |
| 应用商店 | 按目标商店要求准备 | 开发者账号费用及审核要求 |

**扩容顺序建议**：先优化图片尺寸与缓存 → 再提高服务器规格 → 再把 Worker 拆出 → 最后视数据库压力考虑独立数据库/读副本。根据监控数据扩容，不以预估用户量盲目采购资源。

## 九、执行清单

- [ ] 安装并验证 JDK、Node.js、pnpm、Flutter、Git、Docker Desktop、Android Studio。
- [ ] 创建仓库、目录结构、README、`.gitignore` 和 `.env.example`。
- [ ] 提交软件著作权申请（阶段 0 即办，避免阶段 4 排队一个月）。
- [ ] 接入内容审核 API，完成 100 张边界样的预审模拟。
- [ ] 使用 Docker Compose 启动 PostgreSQL 与 Redis。
- [ ] 创建 Spring Boot API：健康检查、数据库迁移、统一异常、OpenAPI。
- [ ] 创建 React 管理端：先实现图片列表、详情和审核。
- [ ] 创建 Node/Sharp Worker：跑通单图校验、缩略图、预览图和失败重试。
- [ ] 人工验证 200–300 张图片的授权证据和壁纸审美。
- [ ] 创建 Flutter Android 项目，打通 API、列表和详情。
- [ ] 实现 `StorageService` 双实现（本地 + OSS 桩）、签名 URL、服务端配额。
- [ ] 实现 `storage-migrate` 命令（本地 → OSS 上传 + 哈希校验）。
- [ ] 完成 PC Web 基础浏览与下载。
- [ ] 完成单机部署、数据库备份恢复演练、日志和告警。
- [ ] 核实 ICP 备案、APP 备案、隐私政策和应用商店要求。
- [ ] 先免费小规模上线观察留存、下载和流量，再决定付费与海外扩展。

---

## 管理端能力分阶段完善计划（v1.4.32 追加）

> 依据 2026-12-16 管理端评审意见整理：可在当前阶段直接补齐的能力已在本版落地，其余按风险与依赖拆到后续阶段，避免一次性引入过大改动。

### 第一阶段 · 已落地（v1.4.32）

- **采集任务**：管理端按「选择图源 → 输入关键词/可选归入分类 → 运行采集 → 查看采集结果与日志」执行；采集结果抽屉上方展示本次采集到的图片缩略图墙（当前存储提供方签名地址，点击打开原图），下方为逐条处理日志；后端条目接口补充 `title / imageId / thumbnailUrl`；日志表支持按图源筛选与自动刷新。
- **用户、角色与接口权限（RBAC）**：Flyway V7 建 `sys_roles` / `sys_role_permissions` 并迁入内置 `admin`（13 个权限点）/`user`（0 权限点）；新增 `@RequirePermission` + `PermissionInterceptor` 对 `/api/admin/**` 逐接口按权限点裁决（未声明默认 403）；`/auth/me` 返回权限点，前端动态过滤菜单 + 页面守卫；支持自定义角色 CRUD 与权限点分组勾选、用户昵称/角色/状态编辑；内置角色不可删除且权限不可改，保护至少一个启用管理员。
- **存储在线配置与运行时切换**：Flyway V8/V9 建 `storage_settings`；`StorageRuntime` 合并数据库覆盖项与环境变量，`StorageRouter` 动态委派 local/s3，`S3StorageService` 按配置版本重建客户端；管理端「存储管理」可在线填写并保存 S3 配置（密钥留空保持原值、永不回显）、探测并同步、在「本地磁盘 / S3」间即时切换（无需重启；切 s3 前自动探测连通性，不可达拒绝切换）。
- **标签多值核对**：图片详情打标、批量加/移除标签、字段 `cms_tags`（`type:name` 数组）、角色权限点、命名词库别名均已为多值集合；本版未改其语义。

### 第二阶段 · 下一阶段（P1）

- **图表与多值标签增强**：仪表盘趋势图（按日采集/入库/审核，多指标图例与多值标签）；图片库按多个标签筛选（后端 `tagIds` 多值参数 + 前端多选）；图源默认标签配置表单化（多值标签选择器）。
- **采集任务增强**：失败条目「重跑失败」按钮与批量重跑、任务进行中流式日志（SSE）、多图源并发任务与定时任务可视化编排、采集结果图片直接跳转图片库详情。
- **RBAC 深化**：按钮级权限隐藏/禁用态、操作审计日志（`sys_audit_logs` 已建表但未接入）、角色权限变更后令牌/会话失效策略、管理员敏感操作二次确认。
- **存储增强**：`storage_settings` 中 S3 密钥加密存储（AES-GCM，密钥来自环境变量）、CDN 域名与回源配置、多桶/多区域切换、对象巡检与孤儿清理。

### 第三阶段 · 后续（P2）

- 审核流水 `cms_review_logs` 页面、单图审核动作流水化与批量审核。
- AI 生图任务与 `generate` 生成型图源、CLIP 自动打标、worker 派生图管线（多尺寸/WebP/EXIF 清洗）。
- 专题编排（`collection`）、用户端运营位、移动端管理适配。

---

## 移动端性能与浏览体验优化计划（v1.4.48 追加）

> 2026-12-21，基于手机端实测反馈：列表加载慢、收藏查看样式单一、缺少左右翻卡式推荐交互。

### 一、列表加载性能：缩略图 / 预览图 / 原图分离

**现状与根因**
- 当前 100 张本地图片原图共约 63 MB，单张 PNG 最大约 3.8 MB；
- 移动端瀑布流直接请求原图 `imageUrl`，`cacheWidth` 只减少解码内存，**网络仍要下载整张原图**；
- Flutter `Image.network` 默认只有内存缓存、无持久磁盘缓存，退出重进会重新下载；
- `/files/**` 服务端当前把整文件读入 `byte[]` 再下发，大图并发会放大耗时与内存占用；
- 标题、分类等元数据本身已是独立字段、可立即渲染，慢的根因是图片体积与重复下载，**不是标题与图片绑在同一个接口**。

**资产拆分**
- 派生管线为每张上架图生成三档资产（保留原图 key 不变）：
  - `thumb`：最长边 480px，WebP q≈78（列表 / 瀑布流 / 收藏缩略图，目标单张 ≤ 60 KB）；
  - `preview`：最长边 1080px，WebP q≈82（详情与全屏查看，目标 ≤ 300 KB）；
  - `original`：原图（仅「保存原图 / 设为壁纸」使用，沿用签名下载）。
- 列表接口新增 `thumbUrl`；详情接口新增 `previewUrl`，`imageUrl` 保留原图语义（兼容旧客户端）。
- 派生图生成幂等、可重跑，未生成时回退原图；由 Worker 派生管线（见前文「worker 派生管线」）统一产出并校验。

**移动端改造**
- 列表 / 收藏 / 翻看统一用 `thumb`，详情 Hero 用 `preview`，并保留 `cacheWidth` 解码上限；
- 引入图片磁盘缓存（LRU + 容量上限，默认 200 MB / 7 天）：退出重进不重复下载；清缓存只清图片缓存，不误删头像 / 背景图 / 令牌；
- 分页预取下一页，首屏优先加载前 6–8 张并配骨架占位；标题、分类、标签先于图片显示；
- 接口与首屏验收目标：同 Wi-Fi 下首屏 ≤ 6 张出现时间 ≤ 1.5s；列表图平均单张流量较原图下降 ≥ 80%；二次进入命中磁盘缓存；连续滑动无明显掉帧。

**服务端下发**
- `FileController` 改为流式输出（避免整文件 `byte[]`）；派生图返回长缓存头（`Cache-Control: private, max-age=86400` 或版本化 key + immutable），保留 `X-Content-Type-Options: nosniff`；
- `/files/**` 签名 TTL 分级：列表/预览图延长（如 1h），原图下载保持短 TTL 与配额校验。

### 二、手机端收藏查看样式

> 不做 PC 端 17 幕幻映秀场全量移植，做轻量、单手可用的 4 种基础样式 + 2 种轻特效；收藏页右上角切换，选择持久化到设置。

**P0 基础样式**
1. **双列瀑布流**（默认，复用现有卡片 + 毛玻璃标题条）；
2. **三列紧凑网格**（只看图，图片占比最大，点按进详情，长按快捷操作）；
3. **单列大图卡片**（一屏 1–2 张，展示标题、分类、分辨率、收藏时间）；
4. **沉浸轮播**（全屏黑底，上下滑切换，底部毛玻璃信息条：标题 / 分类 / 取消收藏 / 保存 / 设壁纸）。

**P1 轻特效样式**
5. **胶片横滑**（横向滚动 + 胶片齿孔边框，松手吸附）；
6. **叠卡翻页**（3 层卡片叠放，点按 / 上滑翻到下一张，带缩放与阴影）。

**通用要求**：切换样式不重新请求、共享已加载数据与缩略图；记住上次选择；收藏页支持按收藏时间 / 分类排序筛选。

### 三、「翻看」探探式左右滑动推荐

**目标**：新增「翻看」页签，以卡片堆叠浏览推荐壁纸；右滑喜欢、左滑不喜欢，反馈反哺推荐排序，降低发现成本。

**交互**
- 入口：底部导航新增「翻看」标签（位于「分类」与「收藏」之间），首次进入显示 3 步手势提示；
- 卡片：最多 3 层（当前 + 后方 2 张缩略预览）；当前卡用 `preview`，后卡用 `thumb`；
- 手势与按钮：
  - 右滑 / ♥ 按钮 = **喜欢**：自动收藏，并计入偏好权重；
  - 左滑 / ✕ 按钮 = **不喜欢**：不再优先推荐，不自动收藏；
  - 上滑或点按卡片 = 查看详情 / 全屏；右下角提供「保存 / 设壁纸」快捷按钮；
  - 左上角 ↶ 撤回最近 1 步（恢复卡片并撤销本次反馈/自动收藏，不误删用户原有收藏）；
  - 飞出动画带旋转 / 透明度 / 色标（喜欢红、不喜欢青灰）；队列见底提示「已看完」。
- 游客可用（`deviceFp` 维度记反馈）；登录后收藏与反馈同步到账号。

**接口与数据（首版最小闭环，Flyway V16）**
- 新表 `cms_swipe_feedbacks`：`id, user_id nullable, device_fp, image_id, action(like|dislike), created_at`；按登录态唯一约束 `(user_id, image_id)` 或 `(device_fp, image_id)`；索引 `(device_fp, created_at)`、`(image_id)`；
- `GET /api/v1/swipe/feed?cursor=&size=10`：返回候选图片（`thumbUrl / previewUrl / width / height / title / category / tags`）与下一页游标；过滤已反馈（喜欢/不喜欢）及下架/私密图片；按「分类/标签偏好分 + 新鲜度/热度」排序，无偏好时按上架时间倒序冷启动；返回不足自动补足；
- `POST /api/v1/swipe/feedback` `{ imageId, action: "like" | "dislike" }`：幂等 upsert；`like` 同时写入收藏（已收藏则跳过）；`dislike` 仅记反馈不删收藏；
- `DELETE /api/v1/swipe/feedback/{imageId}`：撤回最近一次反馈；若 `like` 触发了自动收藏则一并撤销，仅此一次；
- 偏好权重：对 `like` / `dislike` 对应图片的 `category_id` 与标签聚合（喜欢 +1、不喜欢 -1），仅作用于「翻看」队列，不改公开列表与搜索排序；
- 每批 10 张、客户端最多预取 2 批，避免一次拉取过多。

**验收**
- 后端单测：反馈幂等、喜欢自动收藏不重复、不喜欢降权、撤回语义、游客按设备隔离、已反馈图片不再出现；
- 移动端：手势/按钮乐观更新，失败回滚并提示；连续翻 30 张不重复、不卡顿、无明显内存增长；撤回 1 步正确；
- 真机通过后与收藏基础样式一并纳入 **0.2.0** 发布说明。

> **最终落地调整（2026-12-23）**：按「直接看所有、不要看完提示」的体验要求，`feed` 不再硬过滤已反馈图片，改为逐页遍历全部公开上架图片、页内「未反馈优先 + 偏好加权」软排序；游标按窗口末 ID 推进不跳图，客户端在游标到底后自动回卷第一页循环浏览，三层卡片错落堆叠并配独立信息栏。

**实现顺序**：V16 迁移与反馈接口 → 派生图管线与 `thumbUrl / previewUrl` → 移动端缩略图 + 磁盘缓存（性能收益最先显性化）→ 收藏 4 种基础样式 → 翻看页与手势 → 轻特效与推荐加权优化。

> **v1.4.49 口径修正**：派生图最终落地为 `thumb`（960px）+ `blur`（20px）两档，**不再生成 `preview` 档**（详情 / 全屏 / 灯箱直接用原图 `imageUrl`，加载时用 `thumbUrl` 占位）；`thumb` 尺寸按上表 480px 调整时以实际实现 960px 为准。下文新计划均按现行口径（无 `previewUrl`）编写。

---

## 下一阶段迭代计划 · v1.4.49（2026-12-22 拟定，2026-12-23 按 3 → 1 → 2 全部实施）

> 来源：2026-12-22 会话确认的下一步方向。三项均已在 2026-12-23 落地：第 3 项应用发布后台化（ADR-010 / V26）、第 1 项 PC 沉浸式看图、第 2 项移动端翻看与用户上传共享（V27 / V28）。以下保留目标、现状、落地口径与待确认项的最终决定。

### 一、PC 用户端：沉浸式看图 ✅ 已实施（2026-12-23，灯箱内开关模式）

> 已确认口径：做成**灯箱内开关**（保留普通灯箱，不替换），`F` 键或信息栏「沉浸看图」按钮进入，`Esc` 先退出沉浸再按一次关闭灯箱；沉浸偏好持久化到 `localStorage`。

**现状（实施前）**
- 用户端（`apps/portal-web`）看图入口为 `ImageLightbox.tsx`（首页 / 探索 / 收藏复用）：左侧大图区（原图 + 模糊底图占位）+ 右侧常驻信息栏（标题、作者、标签、分辨率、许可、来源、收藏 / 下载原图 / 复制链接）。
- 键盘仅支持 `Esc` 关闭；无全屏、无左右切换相邻图片、无缩放拖拽、无信息栏隐藏；另有独立「幻映秀场」17 幕（`StagePage.tsx`）作为多幕特效浏览页。

**目标（草案）**
- 灯箱内新增**沉浸模式**：全屏（Fullscreen API）查看大图，信息栏与操作条可自动淡出 / 鼠标移动或点击唤回，突出图片本身；
- 支持键盘与手势：`←` / `→` 切换同列表相邻图片（需把列表上下文传给灯箱）、`Esc` 退出 / 关闭、适应屏幕与原始尺寸（100%）切换、滚轮或双击缩放、拖拽平移；
- 保留现有收藏 / 下载原图 / 复制链接能力；沉浸模式与「幻映秀场」定位区分：前者服务单图欣赏，后者保持多幕特效演示。

**待确认**
- 沉浸模式做成**灯箱内开关**（保留普通灯箱），还是直接**替换现有灯箱样式**；
- 是否需要幻灯片自动播放、图片 EXIF / 色板等信息展示、移动端网页（窄屏）是否同步支持；
- 相邻切换是否只覆盖当前列表（首页 / 探索 / 收藏），跨列表不做。

### 二、移动端：多样化看图 + 用户上传共享 ✅ 已实施（2026-12-23，V27 / V28）

#### 2.1 探探式「翻看」（详情沿用 v1.4.48 第三章）
- 交互与接口沿用「三、『翻看』探探式左右滑动推荐」：底部新增「翻看」页签、卡片堆叠、右滑喜欢并自动收藏、左滑不喜欢、撤回最近 1 步、偏好权重仅作用于翻看队列、游客按 `deviceFp` 隔离；
- 落地口径：
  - 迁移号 **V27**（`cms_swipe_feedbacks`、`cms_swipe_preferences`），含登录用户与游客 `deviceFp` 两套部分唯一索引；
  - 卡片展示遵循最终派生档：`thumbUrl`（960）优先、缺失回退 `imageUrl`（原图），`blurDataUrl`（20）作模糊占位，不再有 `preview`；点击卡片进入详情加载高清原图；
  - 接口：`GET /api/v1/swipe/feed?cursor=&size=10`、`POST /api/v1/swipe/feedback`、`DELETE /api/v1/swipe/feedback/{imageId}`；反馈 upsert 幂等，撤回反向扣减偏好且仅撤销本次 like 自动创建的收藏；批量查标签避免 N+1。
- 与收藏页 4 种基础样式（双列瀑布 / 三列网格 / 单列大图 / 沉浸轮播）的关系：首版先交付翻看页签，收藏样式按后续节奏补齐。

#### 2.2 用户选择图片上传共享（UGC 投稿）
- 用户在 App 内选择本地图片投稿，经审核通过后进入公开内容（可被浏览、收藏、下载），合法内容底座增加「UGC 授权」来源；
- 落地口径（**已确认并实施**）：
  - **必须登录账号投稿**（游客可翻看、不可投稿）；**全部人工先审后发**，投稿默认 `PENDING` 不直接公开；
  - 迁移 **V28**（`cms_image_submissions`），状态 `PENDING / APPROVED / REJECTED / REVOKED`；存储 key `ugc/{userId}/{sha256}.{ext}`，`rights_flags` 含 `ugcAuthorized`、作者署名 `Wallora 用户 {userId}`、许可 `UGC 用户授权`，EXIF/GPS 不公开；
  - 限制：JPEG / PNG / WebP / GIF，单张 ≤ 20 MB、最长边 ≥ 600 px、每日配额 5 张（可通过 `wallora.ugc.*` 配置）、SHA-256 去重；错误码 `41002`（额度）/ `42201`（状态冲突）；
  - 审核通过后创建 `cms_images` 并在事务提交后由接入层触发 `ImageDerivativeScheduler` 生成 `thumb` + `blur`；驳回 / 撤回清理存储对象，已通过投稿可「下架」停用关联公开图片；
  - 接口：C 端 `GET /api/v1/submissions`、`POST /api/v1/submissions`（multipart）、`DELETE /api/v1/submissions/{id}`；管理端 `GET /api/admin/submissions?status`、`POST /{id}/approve|reject|takedown`（权限 `images:write`）；
  - 移动端：「我的」与首页顶栏进入「上传共享 / 我的投稿」，选图 → 标题 / 分类 / 授权声明 → 上传 → 状态列表与撤回；管理端「内容管理 → 投稿审核」支持预览、修正分类与标题、通过 / 驳回 / 下架。
- 合规要求：投稿人须承诺拥有著作权或合法授权；提供侵权投诉与下架通道（沿用后续合规计划）。

### 三、应用发布后台化（APK 打包与分发）✅ 已实施（2026-12-23，ADR-010 / V26）

> 已确认默认口径：单渠道 `default` 全量（模型预留 `channel`）、支持强制更新开关（`forceUpdate` / `minVersionCode`）、保留历史版本回滚（`wallora.release.max-history` 默认 20）、APK 经 `StorageService` 归档（local / s3 均可）、权限点 `releases:manage`。

**最终落地口径（2026-12-23 收口，nginx 静态 APK 线已去掉）**
- 唯一发布入口：`node tools/publish-mobile-update.mjs --build --notes "本次更新说明"`（或管理端「系统管理 → 应用发布」），APK 经 `StorageService` 归档，版本与状态保存在 `sys_app_releases`；
- 手机端设置页「服务端地址」填当前后端基址（如 `http://192.168.0.100/wallora` 或 `http://127.0.0.1:17080`），清单与安装包地址按同一基址拼接 `/wallora-update/latest.json`、`/wallora-update/wallora-android.apk`，不再假设必须走 80 端口；
- 后端提供 `/wallora-update/latest.json` 与 `/wallora-update/wallora-android.apk`；nginx 只保留 `/wallora/` 一条反代，去前缀后命中后端该路径，不再托管静态目录或单配 `/wallora-update/` 代理，发布脚本已移除 `--out` 静态模式；
- 校验保持宽松：仅校验 ZIP 魔数、版本格式与 `versionCode` 递增，不做签名 / APK 内部版本强校验，也不强制校验 SHA-256。

**现状（实施前）**
- 发布链路：本地构建 Debug APK → `tools/publish-mobile-update.mjs` 读取 `pubspec.yaml` 版本 → 复制 APK 到本机 nginx 静态目录 `D:/devtools/nginx-1.13.6/html/wallora-update/` 并生成 `latest.json`（versionName / versionCode / apkUrl / size / sha256 / notes / publishedAt）。
- 分发链路：移动端设置页「检查更新」请求同主机标准端口根路径 `/wallora-update/latest.json`，比较 `versionCode` 后经系统 `DownloadManager` 下载安装；当前更新包托管在 nginx 静态目录（`/wallora-update/` 与 `/wallora/wallora-update/` 双路径），nginx 同时承担 `/wallora/` 反代与管理端 / 用户端静态资源。

**目标（草案）**
- 版本与发布记录入库（如 `app_releases`：platform、versionName、versionCode、notes、size、sha256、apk 存储 key、状态、发布 / 下线时间、是否强制更新等，字段以最终确认项为准）；
- 管理端新增「应用发布」页面：上传 APK、填写版本与更新说明、校验 versionCode 单调递增与 SHA-256、发布 / 下线、查看历史版本并回滚；
- 对外版本清单由后端接口动态输出：清单与 APK 统一经 nginx `/wallora/` 去前缀后命中后端 `/wallora-update/*`，另提供后端标准接口（如 `/api/v1/app/releases/latest`）；不再放 nginx 静态目录手工维护；
- nginx 退回**纯公共服务入口**（反向代理 + 可选静态站点），发布动作不再依赖本机目录、管理员权限或重启 nginx；旧版已安装 App 仍可通过兼容路径升级到后台发布的新版本；
- 管理端权限新增发布权限点（如 `app:release`），发布操作写入审计日志。

**待确认**
- 是否需要**强制更新**开关（最低兼容 `versionCode`，低于则必须更新 / 不可跳过）；
- 是否需要**多渠道 / 灰度**（按渠道包、版本号比例或白名单），首版是否单渠道全量即可；
- 是否保留历史版本回滚（保留份数 / 清理策略）与旧版下载入口；
- APK 包存储位置：本机磁盘（复用存储抽象）还是对象存储；Debug / Release 签名与正式上架包是否分开管理；
- 发布权限与审批：是否区分「可上传」与「可发布」角色。

### 建议实施顺序（待确认）

| 顺序 | 事项 | 理由 |
| --- | --- | --- |
| 1 | 应用发布后台化（第三章） | 范围清晰、可独立验收，先替掉 nginx 静态目录手工发布流程 |
| 2 | PC 沉浸式看图（第一章） | 以用户端前端为主，改动局部，交付快 |
| 3 | 移动端翻看（第二章 2.1） | 需新增反馈接口与偏好权重，依赖后端迁移 |
| 4 | 用户上传共享（第二章 2.2） | 涉及存储、审核、配额与合规，范围最大，后置 |

> 实施状态：按用户指定顺序 **3 → 1 → 2** 已全部完成（2026-12-23）；对应 ADR-010、Flyway V26 / V27 / V28、OpenAPI 契约与三端代码均已同步。

---

> 产品方案已稳定，后续功能迭代与版本里程碑见 [CHANGELOG.md](../CHANGELOG.md)。
