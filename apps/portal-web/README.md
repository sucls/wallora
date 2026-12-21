# portal-web · PC 用户端

React 19 + Vite 8 + TypeScript + TanStack Query + React Router 7。壁纸站不需要 SEO，保持纯 SPA。
**浏览、看大图、下载全部匿名可用；只有收藏相关操作才要求登录账号。**

## 已实现页面

| 页面 | 路由 | 说明 |
|---|---|---|
| 首页 | `/` | Hero 主视觉（GSAP 入场 + 鼠标视差 + 三张悬浮壁纸）、分类条、最新上架瀑布流（无限滚动）、幻映秀场入口 |
| 探索 | `/explore` | 关键词搜索（防抖写入 URL）、两级分类筛选（类目 → 子分类，父类目聚合子分类图片）、标签筛选（`?tag=`）、瀑布流无限滚动；筛选状态保存在 URL，可刷新 / 后退 / 分享 |
| 幻映秀场 | `/stage?scene=<id>` | 十七种展示特效的沉浸式预览舞台，支持键盘 `← →` 切换、自动巡演（15s 一幕）、换一批、点击任意场景图片打开灯箱 |
| 我的收藏 | `/favorites` | 未登录显示登录引导；登录后展示收藏列表，取消收藏会实时从列表移除 |
| 大图灯箱 | 任意页面点击图片 / `?image=<id>` | 大图 + 元信息（分辨率、比例、许可、来源）+ 标签芯片（点击按标签筛选）+ 收藏 / 下载原图 / 复制链接；`Esc` 关闭 |
| 登录 / 注册弹窗 | 全局 | 邮箱或手机号 + 密码；注册自动登录；从收藏入口触发时，登录成功后自动继续刚才的收藏操作 |

## 幻映秀场（Mirage Stage）

> **名字：幻映秀场（Mirage Stage）** —— 「同一组壁纸，十七种观看方式」。
> 灵感来自参考项目 `E:/_projects/other/images` 的展示特效（`views/image-*.html` 与 `docs/1~8.png`），JS 全部重写为 React 声明式 + GSAP / CSS 关键帧；
> 其中旋转、照片墙、圆窗、形状、胶卷等场景保留了参考图的调色与布局特征，函数式、画廊为在参考基础上的重设计。路由 `/stage`，场景可深链（如 `/stage?scene=wall`）。

| # | 场景 | 英文名 | 效果要点 | 技术 |
|---|---|---|---|---|
| 01 | 极光瀑布 | Aurora Cascade | 三列瀑布流，图片带模糊上浮逐张出现，极光光斑缓慢漂移，悬停浮起发光 | CSS columns + GSAP stagger + 独立分包 |
| 02 | 拍立得墙 | Polaroid Wall | 白边相纸随手张贴、倾斜错落，呼吸浮动，悬停摆正放大 | GSAP 入场 / 浮动 + CSS hover |
| 03 | 星河轮盘 | Star Rotunda | 3D 封面流环绕中心，自动巡航（悬停暂停），背景随当前图模糊流动，箭头 / 圆点切换 | GSAP 3D transform + perspective |
| 04 | 时空转轮 | Time Wheel | **参考 4.png 旋转效果**：六张竖幅围成 3D 转盘（每张相隔 60°，半径避开相邻卡片穿插），正中正对观众、两侧折向纵深，镜面倒影 + 左右箭头 + 自动旋转 | CSS perspective / preserve-3d + rotateY / translateZ |
| 05 | 百变照片墙 | Chameleon Wall | **参考 5.png 照片墙 / 爱心墙**：四种墙式一键切换——圆角网格、相纸错落（白边相纸随机倾斜叠放）、爱心点阵（42 张照片按 8×9 点阵拼成爱心）、透视相框（3D 透视相框墙）；顶部胶囊切换器与函数曲线同款 | CSS Grid + clip 点阵 + GSAP stagger |
| 06 | 圆窗轮换 | Aperture Wheel | **参考 7.png 特效轮换**：照片贴在大圆圆周上，圆窗是固定视口；左右拖动让大圆滚动，拖过直径 2/3 松手切到下一张、否则回弹，背景为当前照片（虚化压暗 + 交叉淡入）；支持箭头 / 圆点 / 方向键与自动轮播 | `translateY(-R)` 圆周布局 + pointer 拖拽 + 角度缓动 |
| 07 | 浮游形状 | Floating Shapes | **参考 8.png 形状布局**：星形 / 圆心 / 菱形 / 爱心 / 六边形五种裁剪照片化作泡泡，不同大小速度自下而上漂浮，底部紫蓝波浪起伏，悬停暂停 | clip-path + CSS 关键帧（cqh 行程）+ SVG 波浪 |
| 08 | 函数曲线 | Function Curves | 圆形照片沿数学曲线落位，可切换正弦波 / 心形线 / 玫瑰线 / 无穷环 / 螺旋线，曲线描边生长 + 徽章弹入，右下显示公式 | 参数方程采样 + 包围盒归一 + SVG pathLength 描边 |
| 09 | 漫游画廊 | Gallery Walk | **画廊布局**：复式展厅透视墙面，上下两排木框卡纸相框反向缓缓巡游，地面倒影 + 暖色射灯，悬停停住走近，点击看大图 | 3D perspective 平面 + CSS marquee + box-reflect |
| 10 | 聚光胶卷 | Focus Film Roll | **参考 3.png 胶卷布局**：聚光大图可拖动平移、滚轮缩放、双击复位；下方圆角缩略片整排选片，两端箭头支持点击单步 / 长按连发 | pointer 拖拽 + 非 passive wheel 缩放 + scrollIntoView |
| 11 | 魔方画廊 | Prism Cube | 六面立方体，自动缓慢旋转（悬停暂停、移出恢复），可按住拖拽旋转，点击任意一面打开大图；window 指针监听区分点击 / 拖拽，避免指针捕获吞掉点击 | GSAP rotationX/Y + pointer 事件 |
| 12 | 翻页画册 | Flip Folio | **参考 6.png 打开的书的样式**：硬壳封面、暖白纸叠书口、书脊中缝与纸张弯折高光、底部投影；双页微折 3.5°，点击左右页沿书脊 3D 翻页（下一页 / 上一页均有完整翻转动画） | GSAP rotateY 时间线 + preserve-3d |
| 13 | 流光胶片 | Film Reel | 大图模糊拉焦切换 + 底部孔洞胶片条自动滚动定位，自动播放（悬停暂停） | GSAP filter/scale + scrollIntoView |
| 14 | 万花棱镜 | Kaleido Mosaic | 蜂巢网格，多裁剪形状（六边形 / 拱门 / 菱形 / 水滴 / 星形 / 花瓣 / 圆形 / 胶囊），一键换形 | CSS clip-path / border-radius + 关键帧动画 |
| 15 | 心之引力 | Heart Field | 16 张壁纸沿心形曲线围成一圈，入场绽放、呼吸浮动、心跳脉冲 | GSAP stagger + CSS 3D 相纸 |
| 16 | 胶片叠影 | Cinema Stack | **10 张**剧照从左右两侧 3D 飞入（旋转 / 纵深 / 模糊渐清），全部到场后规整**左右交叉叠放**成一摞（偶数偏左、奇数偏右，成对向外错开，每张都露出边缘）；电影遮幅 + 暗角，可重播 / 重新交错，悬停抬起放大 | CSS 变量 transform + 左右成对错开 + preserve-3d |
| 17 | 帧闪剧照 | Flash Frames | **17 张逐张加载**：上一张入场完成后才加载下一张；每张**由小到大平滑放大入场并带青色背后光晕**（scale 0.16→1，1.1s，ease-in-out，filter drop-shadow 光晕先亮后收，正在入场卡片自动置顶），全部到齐后摊开——默认扇形（±34°、±27cqw，可切错落阶梯），卡片带底部渐变蒙层与标题条，悬停抬起发光；**重播从完整图片集换一批**；参考 `docs/reference/doubao_html_20261217_112506.html` | 串行 `onLoad` 驱动 + 内层 `cardGrowIn` 缩放淡入/光晕 + 外层 cqw/cqh 摊开 + 重播 batch 偏移取图 |

实现约束：

- 每个场景是一个独立模块 `src/features/stage/scenes/<Name>.tsx`，`React.lazy` 动态分包（构建产物中每个场景独立 chunk），只接收 `images[]` 与 `onSelect()`，不自行请求数据
- 3D / 动效只用 GSAP 与 CSS，不引入 jQuery / imagesloaded
- 尊重 `prefers-reduced-motion`：关闭 GSAP 动画、背景漂移、自动巡航与自动播放
- 图片一律 `loading="lazy"` + `decoding="async"` + 固定比例占位，避免 CLS
- 动画关键帧集中在 `src/app/animations.css`（Animista 风格：fadeInUp / zoomIn / flipInX / bounceIn / shimmer / float 等），场景专属关键帧在 `src/pages/stage.css`

## 匿名与登录边界

| 能力 | 匿名 | 登录用户 |
|---|---|---|
| 浏览首页 / 探索 / 分类 / 搜索 | ✅ | ✅ |
| 打开大图灯箱、复制链接 | ✅ | ✅ |
| 下载原图（服务端返回 `Content-Disposition: attachment`） | ✅ | ✅ |
| 进入幻映秀场 | ✅ | ✅ |
| 收藏 / 取消收藏、我的收藏列表 | ❌ 弹出登录弹窗，登录成功后自动继续收藏 | ✅ |

登录态：access + refresh 令牌保存在 `localStorage`（`wallora.portal.session`）；请求自动带 `Authorization: Bearer`，
access 过期（2h）时用 refresh（30d）静默续期并重试一次；失败则清理会话并在下一次收藏操作时重新引导登录。

## 本地运行

前置：本机 PostgreSQL（5432）/ Redis 可用，服务端可启动。用户端依赖公开内容接口（见 `docs/api/public-content.md`）。

```bash
# 1. 启动服务端（首次启动会执行 Flyway 迁移；默认 17080）
#    本地演示素材注入（默认关闭）：把 data/seed/ai 中 69 张压缩后的本地测试图导入为上架公开图片
cd apps/server
WALLORA_SEED_LOCAL_ENABLED=true \
WALLORA_ADMIN_EMAIL=admin@example.test WALLORA_ADMIN_PASSWORD=admin-pass-123 \
mvn spring-boot:run

# 2. 安装依赖并启动用户端（http://localhost:17001）
cd apps/portal-web
npm install
npm run gen:api
npm run dev
```

说明：

- 开发服务器端口 **17001**，`/api` 与 `/files` 都代理到 `http://localhost:17080`（可用 `VITE_PROXY_TARGET` 覆盖）。
- 服务端 CORS 白名单默认 `http://localhost:17001,http://localhost:17000`，请用 `http://localhost:17001` 访问。
- 本地素材注入由 `LocalSeedRunner`（`wallora.dev.seed.enabled`）执行：读取 `data/seed/ai/manifest.json`
  （或按分类 slug 分目录扫描），写入对象存储并调用领域方法 `Image.create(...)` + `publish(null)` 置为上架公开，
  来源 `local-ai`、许可标注 `本地测试素材（AI 生成）`；按 `(source, external_id)` 幂等，重复启动自动跳过。
  素材从本地 `AI.zip` 挑选并按 1600px 长边压缩（原图仍在 `C:/Users/su_ch/Pictures/AI.zip`，`data/` 不入 Git）。
  该 runner **仅用于本地联调，生产禁止开启**；正式内容仍须走审核流上架。
- 也可用环境变量指定绝对路径：`WALLORA_STORAGE_ROOT=E:/projects/platform/wallora/data`、
  `WALLORA_SEED_LOCAL_DIR=E:/projects/platform/wallora/data/seed/ai`（从仓库根目录运行 jar 时使用）。

## 构建与验证

```bash
npm run build        # tsc --noEmit 严格类型检查 + vite 生产构建
npm run smoke:ui     # 无头浏览器全流程冒烟（58 项检查，截图输出到 .smoke/）
```

`smoke:ui` 使用本机 Edge（Chromium 内核，`playwright-core` 驱动，可用 `EDGE_PATH` 覆盖）覆盖：
匿名首页 → 灯箱 → 未登录收藏触发登录弹窗 → 注册并自动完成收藏 → 我的收藏 → 探索搜索 / 分类筛选 →
幻映秀场 17 个场景切换与交互（首页特效数量与注册表一致 / 转轮六张环形排布与下一张 / 照片墙四墙式：圆角网格、相纸错落、爱心点阵 42 张、透视相框 / 圆窗切换 / 形状 5 种裁剪 / 函数切换 / 画廊 28 框 / 胶卷切换与缩放 / 轮盘 / 魔方自动旋转、悬停暂停、点击开大图、拖拽 / 翻页画册精装书结构与翻页 / 胶片 / 换形 / 胶片叠影的入场/左右交叉/重播与重新交错、帧闪剧照的入场/扇形摊开/标题条/切换错落阶梯/重播 / 自动巡演）→
退出登录后收藏页拦截 → 390px 移动端无横向溢出；浏览器控制台零错误，失败项退出码为 1。
需要先启动服务端与 `npm run dev`。

## 目录结构

```
src/
├─ pages/                    # 页面：HomePage / ExplorePage / StagePage / FavoritesPage / NotFoundPage + stage.css
├─ features/stage/scenes/    # 幻映秀场 17 个场景（懒加载分包）、类型与共享工具、场景注册表
├─ components/               # AppLayout、AuthModal、ImageLightbox、MasonryGrid、ImageTile、CategoryChips、Logo、AuroraBackground、SkeletonGrid
├─ context/                  # AuthContext、LightboxContext、ToastContext
├─ hooks/                    # useFavorites（收藏 id 集合 + 乐观更新 + 登录后续操作）
├─ services/                 # http（令牌/续期/解包/错误归一）、session、auth、content、favorites、api-types（生成）
├─ app/                      # queryClient、global.css、animations.css（Animista 风格关键帧）
├─ App.tsx                   # 路由表
└─ main.tsx                  # Provider 装配
```

## 约束

- 类型从 `contracts/openapi.yaml` 生成（`npm run gen:api` → `src/services/api-types.ts`），**禁止手写后端结构 interface**
- 服务端状态用 TanStack Query；全局 store 只放会话与 UI 状态
- 错误文案直接展示服务端 `message`；4xx 查询不重试，网络抖动最多重试 1 次
- 令牌失效时统一清理会话；登录弹窗成功后通过 `completeAuth()` 执行挂起操作
- 图片地址一律使用后端返回的有时效签名 URL（`/files/...?exp=&sig=`），前端不拼存储路径
- `prefers-reduced-motion` 下关闭所有非必要动画；页面与场景在 390px 宽度下无横向溢出

## 后续可扩展

- 编号 / 尺寸筛选、色系筛选（依赖标签与归档数据）
- 专题页（`cms_collections`）、分类落地页
- 下载配额与下载历史（依赖配额正式接入前端展示）
- 场景更多玩法（场景切换转场音效 / 氛围音乐开关、照片墙自定义布局等）
