# ADR-003：用户端匿名浏览、公开内容链路与「幻映秀场」

- 状态：已采纳
- 日期：2026-12-15
- 相关：`apps/portal-web`、`apps/server`（`PublicContentController` / `FileController`）、`modules/wallora-content`、`modules/wallora-storage`、方案 5.3 / 7.8

## 背景

管理端与认证、采集链路已就绪，但图片入库后全部停留在 `pending_review`，且没有公开查询接口、文件下发接口与收藏能力，
portal-web 无法展示真实数据。同时参考项目 `E:/_projects/other/images` 的瀑布流、照片墙、3D 旋转、翻书、花样裁剪、
特效轮换等展示效果需要以 React 方式重建，并给用户一个可集中观赏这些效果的场景。

## 决策

1. **匿名可用，登录只用于账号能力**：公开内容接口（列表 / 详情 / 分类 / 签名文件下发）不要求令牌；
   收藏（增删、id 列表、收藏列表）要求登录账号，游客令牌不满足（`AuthContext.requireUserId()`）。
   用户端在未登录点击收藏时弹出登录/注册弹窗，成功后自动继续刚才的收藏（pending action）。
2. **公开链路只暴露「已上架 + 公开 + 可分发」内容**：`ImageQueryService.page/detail` 在 SQL 与服务层双重过滤
   `status='published' AND visibility='public'`，详情额外校验 `isDistributable()`；非上架统一返回 `42002`，
   不暴露存在性。收藏只允许收藏符合条件的内容。
3. **URL 绝不落库，由服务端现算签名地址**：列表 / 详情响应里的图片地址由 `StorageService.signedUrl(key, 21600s)` 生成；
   `StorageService` 增加 `verifySignature` 与 `read` 默认方法，本地实现为 HMAC 校验 + 磁盘读取，`FileController`
   提供 `GET /files/**` 下发（支持 `download=1` 触发附件下载）；切 OSS 时为 CDN 直连，不改业务。
4. **展示特效命名为「幻映秀场」（Mirage Stage）**：路由 `/stage?scene=<id>`，含八个场景——极光瀑布、拍立得墙、
   星河轮盘、魔方画廊、翻页画册、流光胶片、万花棱镜、心之引力。每个场景独立文件、`React.lazy` 分包、只接收
   `images[]` 与 `onSelect()`；动效用 GSAP 时间线 + Animista 风格 CSS 关键帧；尊重 `prefers-reduced-motion`；
   支持 `← →` 切换与 15 秒自动巡演；场景注册表集中在 `features/stage/scenes/index.ts`。
5. **前端类型继续以契约为唯一来源**：`contracts/openapi.yaml` 增补公开内容、收藏与 `/files/{key}` 定义，
   admin-web 与 portal-web 均通过 `npm run gen:api` 生成类型，禁止手写后端结构 interface。
6. **本地素材注入仅作开发工具**：`LocalSeedRunner`（`wallora.dev.seed.enabled`，默认 false）读取 `data/seed/ai`
   清单，通过 `Image.create(...)` 与 `publish(null)` 上架本地测试图；按 `(source, external_id)` 幂等；
   生产不得开启，正式内容仍须经审核流。

## 影响

- 用户端首屏不依赖登录，转化门槛低；收藏与后续账号能力（收藏夹、下载历史）集中在登录后。
- 内容安全闸门仍由状态机与可见性保证；本地测试素材在库内标记来源 `local-ai`、许可 `本地测试素材（AI 生成）`，
  不会与正式内容混淆。
- 签名 URL 有效期 6 小时，页面长时间停留后刷新即可获得新链接；后续接入 OSS/CDN 时只需替换存储实现。
- 幻映秀场每个场景独立 chunk，首屏只加载当前场景；新增场景只需在 `scenes/` 增加组件并登记到 `SCENES`。
- 本地图片文件位于 `data/`（已忽略提交），不进入版本库。

## 追加：补齐参考站特效（v1.4.19）

对照参考项目 `E:/_projects/other/images` 的 8 张截图（`docs/4.png` 旋转、`5.png` 照片墙 / 爱心墙、`7.png` 特效轮换、`8.png` 形状布局）与 `views/image-*.html`，在原有 8 幕基础上新增 7 幕并重排为 15 幕：

- **时空转轮**（4.png）：`rotateY(offset * 40deg) translateZ(radius)` 围成 3D 转盘，`-webkit-box-reflect` 镜面倒影，箭头 / 点选切换，4.6s 自动旋转且悬停暂停。
- **百变照片墙**（5.png）：`默认 / 照片墙 / 爱心墙 / 3D墙` 四种墙式；爱心墙沿用参考项目的 8×9 区间点阵（42 个有效格）按序填入图片。
- **圆窗轮换**（7.png，v1.4.19 初版，v1.4.21 重做）：圆窗为固定圆形视口，所有照片贴在一个大圆圆周上（`R = d / (2·sin(π/n))`，`n=12`，图片圆为视口的 1.08 倍以避免滚动露缝）；`position` 为不回绕步数，`wheelAngle = position·step + dragAngle`，拖动实时旋转整个大圆，拖满一个圆窗直径对应滚过一张，松手时过直径 2/3 提交、否则回弹；箭头、圆点、方向键与 4.6s 自动轮播同向滚动；背景为当前照片（`blur 7px` + 压暗遮罩）双层交叉淡入，圆窗外圈沿用 `conic-gradient` 渐变描边 + 旋转光晕。
- **浮游形状**（8.png）：`clip-path` 五种形状 + `shapeRise` 关键帧（`cqh` 行程、负 delay 均匀分布、悬停暂停）+ 底部 SVG 双层紫蓝波浪。
- **函数曲线**：统一用参数方程 `sample(t)` 采样 26 点，按包围盒归一到 0~100%；`func-field` 以 `aspect-ratio` 保持曲线比例；曲线用 `pathLength=1` + `stroke-dashoffset` 描边生长。
- **漫游画廊**：3D 透视平面承载两排相框，CSS `marqueeLeft / marqueeRight` 反向循环，悬停暂停。
- **聚光胶卷**（3.png）：预览区支持指针拖动平移（限位）、非 passive `wheel` 缩放、双击复位；缩略片条 `scrollIntoView` 自动居中，箭头长按 420ms 后每 190ms 连发。

约束保持一致：每个场景独立懒加载 chunk、只接收 `cms_images` 与 `onSelect`、尊重 `prefers-reduced-motion`、390px 无横向溢出。导航栏 15 项在桌面端内部滚动、移动端横向滚动。
