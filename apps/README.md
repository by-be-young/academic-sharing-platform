# apps/ — 前端应用（npm workspaces）

工作区根在**仓库根目录**（见 `package.json` 的 `workspaces`），每个应用/包可独立构建，
共享依赖上提到根 `node_modules`。

> 当前包含 web 与 ui-tokens 两个工作区包，下表其余目录为规划。web 已实现首页、检索、成果详情、学者门户与认领、工作台、统计、管理后台与登录注册等 22 个页面视图，业务页面经网关访问真实服务，首页概览等展示区保留明确标注的静态样例。
> Vitest 已接入并纳入 CI；浏览器验收脚本见 tools/ui/README.md；api-client 生成器按计划接入。修改前读 apps/AGENTS.md 与现状导航。

| 应用/包 | 说明 | 主要使用者 |
| --- | --- | --- |
| `web/` | 学术门户：首页、成果检索、学者检索、学者门户、成果详情、认领申请、统计分析 | 访客、科研人员 |
| `admin-web/` | 管理后台：采集任务管理、认领审核、消歧工作台、审计日志、字典维护 | 平台管理员 |
| `packages/ui-tokens/` | **设计令牌唯一来源**（档案工业风 v2.1：纸墨中性色、信号黄、直角容器与胶囊按钮，见 UI 视觉规范） | 全部前端应用 |
| `packages/api-client/` | 预留的生成客户端包（当前仅有占位；前端经 `web/src/api/client.ts` 薄封装与 `web/src/api/contract.ts` 类型访问网关） | 规划 |
| `packages/shared-utils/` | 日期、格式化、校验等通用工具 | 全部前端应用 |

## 快速开始（仓库根目录执行）

```bash
npm install     # 安装全部前端依赖（一次即可）
npm run dev     # 启动门户前端 → http://localhost:5173
npm run build   # 类型检查 + 生产构建
```

也可进入具体应用目录单独执行：`cd apps/web && npm run dev`。

## 约定

- **目录结构**：当前视图在 `src/views/`；其他目录按功能逐步建立，目录结构与实现状态以实际工程为准
- **禁止**：在组件里手写请求 URL（统一经 `apps/web/src/api/client.ts`，类型见 `apps/web/src/api/contract.ts`）；硬编码颜色值（必须用 `ui-tokens` 变量）；使用超范围圆角、阴影或渐变（视觉红线，见设计文档 §9.3.8）
- **筛选状态**：检索类页面的查询条件必须同步到 URL Query，保证可分享、可回退
- **权限**：路由守卫集中处理，页面内不做权限判断逻辑
- **测试**：业务组件 Vitest 单测；关键流程（检索→详情、认领提交）Playwright E2E

## 状态分层

`组件局部状态 → Pinia 域 store（跨页共享） → 服务端数据（api/client.ts 封装 + 缓存）`
