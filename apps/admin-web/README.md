# admin-web · 后台管理端

React + Ant Design Pro。面向运营与审核，不做 C 端交互。

## 为什么在这个位置

`apps/` 下每个子目录都是一个**可独立构建、独立部署**的应用；业务规则不写在前端，
只做展示与操作编排，所有判断走服务端接口。

## 计划结构

```
src/
├─ pages/                 # 按业务域分目录，与 modules 对应，不按技术层分
│  ├─ dashboard/          # 仪表盘：入库量、审核积压、下载量、额度耗尽次数
│  ├─ content/            # 图库管理：列表、详情、批量上下架
│  ├─ review/             # 审核队列：待审、通过/驳回、批量操作
│  ├─ taxonomy/           # 分类树与标签管理
│  ├─ collection/         # 专题编排
│  ├─ ingest/             # 图源注册、采集批次、失败明细、重放
│  └─ account/            # 用户与订单（阶段 5 启用）
├─ services/              # 接口封装，类型由 contracts/ 生成，不手写
├─ components/            # 跨页面复用组件
├─ layouts/               # 框架布局
└─ config/                # 路由、权限、主题
```

## 初始化（阶段 2 执行）

```bash
cd apps/admin-web
npm create vite@latest . -- --template react-ts
npm i antd @ant-design/pro-components @tanstack/react-query react-router-dom
```

## 约束

- 类型从 `contracts/openapi.yaml` 生成，禁止手写 interface 描述后端结构
- 服务端状态用 TanStack Query，全局 store 只放 UI 状态（主题、侧栏）
- 每个页面完成后跑一次 `web-design-guidelines` 审查，问题清零再合并
