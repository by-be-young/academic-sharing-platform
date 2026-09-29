# apps/ — 前端应用（npm workspaces）

工作区根在**仓库根目录**（见 `package.json` 的 `workspaces`），每个应用/包可独立构建，
共享依赖上提到根 `node_modules`。

| 应用/包 | 说明 | 主要使用者 |
| --- | --- | --- |
| `web/` | 学术门户：首页、成果检索、学者检索、学者门户、成果详情、认领申请、统计分析 | 访客、科研人员 |
| `admin-web/` | 管理后台：采集任务管理、认领审核、消歧工作台、审计日志、字典维护 | 平台管理员 |
| `packages/ui-tokens/` | **设计令牌唯一来源**（工业编辑风：纸墨中性色 + 单一信号强调色 + 小圆角几何 + 宽幅胶囊按钮，见设计文档 §9.3） | 全部前端应用 |
| `packages/api-client/` | 由 `contracts/openapi/` 生成的类型安全客户端 | 全部前端应用 |
| `packages/shared-utils/` | 日期、格式化、校验等通用工具 | 全部前端应用 |

## 快速开始（仓库根目录执行）

```bash
npm install     # 安装全部前端依赖（一次即可）
npm run dev     # 启动门户前端 → http://localhost:5173
npm run build   # 类型检查 + 生产构建
```

也可进入具体应用目录单独执行：`cd apps/web && npm run dev`。

## 约定

- **目录结构**：`src/{api,components,composables,layouts,pages,router,stores,styles,types}`
- **禁止**：在组件里手写请求 URL（必须经 `api-client`）；硬编码颜色值（必须用 `ui-tokens` 变量）；使用超范围圆角、阴影或渐变（视觉红线，见设计文档 §9.3.8）
- **筛选状态**：检索类页面的查询条件必须同步到 URL Query，保证可分享、可回退
- **权限**：路由守卫集中处理，页面内不做权限判断逻辑
- **测试**：业务组件 Vitest 单测；关键流程（检索→详情、认领提交）Playwright E2E

## 状态分层

`组件局部状态 → Pinia 域 store（跨页共享） → 服务端数据（api-client 封装 + 缓存）`
