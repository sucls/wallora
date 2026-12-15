# portal-web · PC 用户端

React + Vite（纯 SPA）。壁纸站不需要 SEO，不必上 Next.js。

## 计划结构

```
src/
├─ features/              # 按功能域分，一个功能一个目录
│  ├─ browse/             # 瀑布流浏览、虚拟滚动
│  ├─ search/             # 检索与筛选（分类、色系、比例、分辨率）
│  ├─ detail/             # 大图详情、下载、设为壁纸说明
│  ├─ collection/         # 专题页
│  ├─ account/            # 登录、收藏同步
│  └─ gallery/effects/    # 浏览特效，见下
├─ shared/                # UI 基础组件、hooks、工具
├─ services/              # 接口封装（类型由 contracts/ 生成）
└─ app/                   # 路由与全局 Provider
```

## 特效的落位与开关

参考项目 `E:/_projects/other/images` 的 11 个特效**只可复用 CSS 与视觉参数，JS 需重写为 React 声明式**
（原实现基于 jQuery 与 `document.createElement`，与虚拟 DOM 冲突）。复现方式：

```
features/gallery/effects/
├─ Masonry.tsx      # 瀑布流（首版必开，主浏览页）
├─ PhotoWall.tsx    # 照片墙（首版必开，分类/专题）
├─ ShapeClip.tsx    # 花样裁剪（纯 clip-path，首版可开）
├─ Cube3D.tsx       # 3D 立方体（懒加载，默认关）
├─ BookFlip.tsx     # 翻书（懒加载，默认关）
└─ index.ts         # feature flag 注册表
```

每个特效只接收 `images[]` 与 `onSelect()`，**不自行请求数据**。

## 约束

- 不引入 jQuery / imagesloaded；懒加载与布局由 React + CSS 负责
- 3D 类特效必须 `dynamic import()`，不进入首屏 bundle
- 图片一律 `loading="lazy"` + 固定比例占位，避免 CLS
- 尊重 `prefers-reduced-motion`
