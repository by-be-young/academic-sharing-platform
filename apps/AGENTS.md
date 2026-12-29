# 前端 Agent 约束

先读根 `AGENTS.md`，再读 `apps/README.md`、目标包 README 与
`docs/05-构件设计/ui/视觉规范.md`。本文件中的路径相对仓库根。

- npm 工作区根是根 package.json；目前只有 web、ui-tokens，其他包为规划。
- 当前页面在 `apps/web/src/views/`，禁止按目标目录树假设 pages/api-client 已存在。
- 颜色/间距/圆角/动效来自 ui-tokens；公共按钮复用 ActionButton，保留视觉红线。
- 只经网关 HTTP；请求经 `apps/web/src/api/client.ts` 薄封装、类型在 `apps/web/src/api/contract.ts` 按 `contracts/` 维护（`packages/api-client/` 生成器未建立）；未接入接口保留明确静态样例，不假造接口。
- 保留核心组件/composable 的中文职责注释；TS 强类型，不写无依据的兼容层。
- 功能规则先有相关 SPEC；类型/构建检查不能替代业务与界面验证。
- 在仓库根运行 `npm run typecheck`、`npm run build`、`npm run check:docs`；
  相关页面人工验证，记录未建立的单测/E2E，不能报全测通过。
