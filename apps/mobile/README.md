# mobile · 安卓端（Flutter）

首个客户端。壁纸是手机场景，PC 端与后台是配套，不是主路径。

## 计划结构

```
lib/
├─ app/                   # 入口、路由、主题、依赖注入
├─ features/              # 按功能域分，与 portal-web 命名保持一致
│  ├─ browse/             # 双列瀑布流、分类页
│  ├─ detail/             # 大图详情、上下滑动切换
│  ├─ search/             # 搜索建议、历史、筛选
│  ├─ download/           # 下载、保存相册、额度校验
│  ├─ favorite/           # 收藏与收藏夹
│  └─ account/            # 游客态、登录、权益
├─ core/
│  ├─ network/            # API 客户端：手写薄封装（鉴权、重试、错误码）
│  ├─ models/             # 由 openapi-generator 生成的 dart model
│  ├─ storage/            # 本地缓存与偏好
│  └─ platform/           # MethodChannel：设壁纸等原生能力
└─ shared/                # 通用组件
```

## 两条实现约束

1. **代码生成只生成 model**。`openapi-generator` 的 dart client 质量一般，鉴权与错误码
   统一处理要手写一层薄封装，否则每个接口都要重复拼 token 与解析错误。
2. **「设为壁纸」必须写原生代码**。`WallpaperManager` 需经 MethodChannel 调用；「分别设桌面/锁屏」
   在 Android 7+ 行为不一致，部分国产 ROM 不支持锁屏设置。首版先用系统分享兜底，
   设壁纸作为阶段 1 收尾项，不阻塞主流程。

## 特效策略

概不逐一对齐 Web 端。只保留瀑布流与淡入过渡：动效在移动端是电量与流畅度的净支出，
特效只作为 PC 端与运营专题的差异点存在。
