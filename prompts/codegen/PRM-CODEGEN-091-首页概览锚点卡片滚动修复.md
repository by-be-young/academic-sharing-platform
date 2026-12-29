---
id: PRM-CODEGEN-091
category: codegen
purpose: 修复首页概览「学科方向」「成果类型」指标卡点击后仅地址变化、页面不滚动的问题：路由滚动策略支持锚点落位，重复点击同一锚点仍会滚动
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/HomeView.vue, apps/web/src/router/index.ts, apps/web/src/__tests__/routes.smoke.spec.ts]
outputs: [apps/web/src/views/HomeView.vue, apps/web/src/router/index.ts, apps/web/src/__tests__/routes.smoke.spec.ts]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 同页仅哈希变化时 vue-router 不会调用浏览器默认锚点滚动，需在 scrollBehavior 显式返回目标区块落点；同一哈希重复点击属于重复导航，不会再次触发滚动，需在页面侧补滚动
taskId: 首页概览锚点卡片滚动修复
group: 共同维护
stage: 代码编写第二阶段
baseline: a807d629
---

# 首页概览锚点卡片滚动修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈“这两个按钮点了只有URL变化，页面实际没变”并附首页档案概览截图
> **下游文档**：[视觉规范](../../docs/05-构件设计/ui/视觉规范.md) v3.26、[UI设计说明书](../../docs/05-构件设计/ui/UI设计说明书.md) v1.26、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用户在总览（首页）档案概览点击「学科方向」或「成果类型」指标卡，二者是指向页内锚点 `#hm-disciplines` 与 `#hm-types` 的 `RouterLink`。点击后地址栏变为 `/#hm-disciplines` 或 `/#hm-types`，但页面停在原地，既不滚动也不切换内容。

根因有两处：`router/index.ts` 的 `scrollBehavior` 对同页导航（`to.path === from.path`）直接返回 `false`，而 SPA 路由导航不会触发浏览器默认的哈希滚动，导致 `#hm-*` 变化后无人滚动；另外地址已含同一哈希时再次点击属于重复导航，不会触发滚动钩子。

## 2. 提示词正文

```text
这两个按钮点了只有URL变化，页面实际没变
```

## 3. 边界与验证

- 路由：`router/index.ts` 的 `scrollBehavior` 增加锚点分支。同页仅锚点变化时按 `html { scroll-padding-top }` 计算目标区块落点并平滑滚动，缺少目标时返回 `false`；跨页带锚点进入时在出场过渡放行后等待目标区块挂载再落位；首屏直接打开带锚点地址时同样等待并落位；同页筛选、分页与轮询仍保留原位置。
- 首页：`HomeView.vue` 概览指标卡增加点击兜底，地址已含同一锚点时主动把目标区块滚入视野，重复点击仍有响应。
- 测试：`routes.smoke.spec.ts` 滚动策略补同页锚点、同哈希与缺失目标、跨页带锚点、首屏带锚点用例，首页断言补两条锚点 `href`。
- 文档：视觉规范升 v3.26、UI 设计说明书升 v1.26，更新概览指标卡交互说明。
- 验证：`npm run typecheck`、`npm run test --workspace @asp/web`（20 文件 337 项，新增 3 项）、`npm run build`、`npm run check:docs` 通过；本地构建产物接公网网关在 Chrome 1366 与 375 宽实测：点击学科方向 `scrollY` 774→1295、学科区块顶边落在 96px（等于 `scroll-padding-top`）；点击成果类型 774→1002、类型区块顶边 96px；同哈希重复点击 300→1002；直接打开 `/#hm-disciplines` 与 375 宽点击同样落位。
- 发布：以 `origin/develop`（`e51b197d`）隔离工作树应用本改动后构建（避免带入工作区其他在途改动），ECS 备份现网 dist 并仅重建 `scholaris-web-1`，60 个文件逐项校验通过，入口 `assets/index-_mZMnkvF.js`，其他容器未变，旧镜像保留为 `scholaris-web:before-web-ui-anchor-20261229`；公网 `https://124.70.96.229` 复走查点击与先本地一致，截图存 `build/ui/verify-anchor/public-*.png`。