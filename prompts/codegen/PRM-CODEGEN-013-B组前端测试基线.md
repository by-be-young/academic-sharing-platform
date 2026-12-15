---
id: PRM-CODEGEN-013
category: codegen
purpose: "为 C1-07 建立前端测试基线：安装 Vitest 并补组件与路由冒烟测试"
version: "1.0.0"
model: "未提供精确模型标识"
owner: 刘正阳
created: "2026-12-07"
lastEvaluated: "2026-12-07"
effectScore: 3
inputs: ["apps/web/package.json", "apps/web/vite.config.ts", "apps/web/src/router/index.ts", "apps/web/src/components/ResultCard.vue", "docs/05-构件设计/ui/UI设计说明书.md"]
outputs: ["apps/web/vite.config.ts", "apps/web/src/__tests__/routes.smoke.spec.ts", "apps/web/src/__tests__/result-card.smoke.spec.ts", "apps/web/README.md"]
relatedSpec: "SPEC-PORT-001"
notes: "只建立最小测试基线，不替代 C1-07 的页面 01～04 状态测试；审核人留 TODO。"
taskId: "C1-07（前置基线）"
group: "B"
stage: "代码编写第一阶段"
baseline: "a9c8057"
---

> 当前审核人：吕海齐（待复核）。历史提示词原文见下。

# B 组前端测试基线（Vitest 冒烟）

C1-07 的完成标志要求 `npm run test --workspace @asp/web -- --run` 通过，但 `apps/web` 只有 `vitest run` 脚本，没有安装 `vitest`，命令直接报 `'vitest' is not recognized`。本次只补齐测试基线，不实现页面接入。

做法：在 `apps/web` 增加 `vitest`、`@vue/test-utils`、`jsdom` 三个开发依赖；`vite.config.ts` 改用 `vitest/config` 的 `defineConfig`，声明 `environment: 'jsdom'`、`include: ['src/**/*.spec.ts']`；新增两组冒烟用例——路由表固定首页、检索、学者目录、学者门户、成果详情五条路由的 name 与 path 及 not-found 兜底；`ResultCard` 固定编号、标题、作者机构、类型、被引与著录完整度的渲染，以及点击抛出 `open` 事件、缺失年份与被引时不伪造数据。

边界：不改页面业务字段与交互，不引入 e2e 框架，不把冒烟测试当作 C1-07 的成功/空态/403/局部失败验收；真实接口验收留给 C1-10。验证要求：`npm run test --workspace @asp/web -- --run`、`npm run typecheck`、`npm run build` 三条均通过。
