---
id: PRM-CODEGEN-030
category: codegen
purpose: 在代码第二阶段 B 组分支上把统计页、学者门户与门户维护页从 demo/原型接入真实接口
version: "1.0.0"
model: "deepseek-flash (DeepSeek Harness)"
owner: 刘正阳
created: "2026-12-19"
lastEvaluated: "2026-12-19"
effectScore: 4
inputs:
  - 共享任务台账 C2-08
  - docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md
  - contracts/openapi/stats.openapi.yaml
  - contracts/openapi/scholar.openapi.yaml
  - contracts/openapi/common.openapi.yaml
  - docs/05-构件设计/ui/pages/03-学者门户页.md
  - docs/05-构件设计/ui/pages/06-统计分析页.md
  - apps/web/src/api/client.ts
  - apps/web/src/views/StatsView.vue
  - apps/web/src/views/ScholarView.vue
  - apps/web/src/views/ProfileManageView.vue
  - 前置依赖 C2-01、C2-02、C2-05 与 C1-07 的实际实现与样例
outputs:
  - apps/web/src/api/contract.ts
  - apps/web/src/api/client.ts
  - apps/web/src/views/StatsView.vue
  - apps/web/src/views/ScholarView.vue
  - apps/web/src/views/ProfileManageView.vue
  - apps/web/src/components/StatsSnapshotMeta.vue
  - apps/web/src/components/ScholarNetworkGraph.vue
  - apps/web/src/components/FieldForecastPanel.vue
  - apps/web/src/components/PortalCompleteness.vue
  - apps/web/src/components/VisibilityControl.vue
  - apps/web/src/components/ScholarOutputList.vue
  - apps/web/src/__tests__/stats-portal-views.spec.ts
  - docs/06-测试/C2-08统计与门户前端接入测试报告.md
  - docs/10-过程记录/交接/C2-08-20261219-交接.md
relatedSpec: specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md、specs/portal/SPEC-PORT-001-门户认领与审核流程.md
notes: 不修改契约与后端；页面只经网关请求 /api/v1/**。统计快照状态、无路径、预测不可用与 403/409 分开呈现，缺失不补零；写操作携带 Idempotency-Key 与当前版本。
taskId: "C2-08"
group: "B"
stage: "代码编写第二阶段"
baseline: "62f2c3f"
---

# B 组 C2-08 统计与门户前端接入

## 任务

在 `group-b/stage2-code`（前置 C2-01、C2-02、C2-05、C2-07 已合入）基础上，把 `StatsView`、`ScholarView`、`ProfileManageView` 从 demo/原型接入真实网关接口。

## 要求

1. 更新 `apps/web/src/api/contract.ts` 与 `client.ts` 的类型化客户端，覆盖统计七项接口、学者成果/时间线/合作者/完善度读接口以及门户资料、可见性与成果新增写接口；写操作支持 `Idempotency-Key`，合作者读取响应头快照与分页。
2. 统计页完成领域必填、范围筛选、总览、机构排名固定快照分页、领域趋势、合作网络筛选、路径、度中心度、预测标注与相关成果入口；覆盖加载、空态、403、失败及 `not_generated`、`refreshing`、`refresh_failed`、`ready + no_data`、`no_path`、`insufficient_data`、`prediction_unavailable` 文案。
3. 学者门户接入成果列表/时间线双视图、合作者分页与完善提示；完善提示只向已认领学者展示入口，403 不泄漏受保护内容。
4. 门户维护页接入门户资料更新、可见性整体设置、完善度缺项与关联成果读取、新增成果最小表单；处理版本冲突 409、权限 403、字段校验 422 与重复提交。
5. 不改后端契约、不改数据库直连、不引入新依赖；组件复用 `ActionButton`、`StatePanel` 与现有样式类；中文注释说明职责。
6. 验证：`npm run typecheck`、`npm run build`、`npm run test --workspace @asp/web -- --run`、`npm run check:docs`。

## 边界

- 不修改 `contracts/`、`specs/`、后端 Java/Python 代码与数据库迁移。
- 修改/解除关联成果需要成果版本号，当前读契约的 `OutputSummary` 未提供版本字段，页面只提供新增入口并在测试报告中登记该缺口，不虚构版本号。
- 真实网关与全栈联调留给 C2-10，本任务以类型化客户端、类型检查、构建与组件/路由测试为验证证据。
