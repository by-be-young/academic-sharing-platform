---
id: PRM-CODEGEN-015
category: codegen
purpose: "B 组 C1-07 前端检索与详情页接入：类型化客户端、页面 01～04 与状态测试"
version: "1.0.0"
model: "按工具类别记录模型标识"
owner: 刘正阳
created: "2026-12-07"
lastEvaluated: "2026-12-07"
effectScore: 3
inputs: ["contracts/openapi/search.openapi.yaml", "contracts/openapi/scholar.openapi.yaml", "contracts/openapi/output.openapi.yaml", "contracts/openapi/common.openapi.yaml", "contracts/openapi/auth.openapi.yaml", "specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md", "docs/05-构件设计/ui/pages/01-成果检索页.md", "docs/05-构件设计/ui/pages/04-成果详情页.md"]
outputs: ["apps/web/src/api/contract.ts", "apps/web/src/api/client.ts", "apps/web/src/api/format.ts", "apps/web/src/components/StatePanel.vue", "apps/web/src/components/SummaryList.vue", "apps/web/src/views/SearchView.vue", "apps/web/src/views/ScholarsView.vue", "apps/web/src/views/ScholarView.vue", "apps/web/src/views/OutputView.vue", "apps/web/src/__tests__"]
relatedSpec: "SPEC-PORT-001、SPEC-ETL-001"
notes: "字段以 OpenAPI 契约为准，校正前端本地类型；真实接口验收留给 C1-10。"
taskId: "C1-07"
group: "B"
stage: "代码编写第一阶段"
baseline: "0fe515d"
---

# B 组前端检索与详情页接入

在 `feature/frontend/c1-07-b`（组分支 + C1-06 + 检索依赖修复）上，把页面 01～04 从静态样例切到契约客户端。先按 OpenAPI 建 `src/api/contract.ts`：`OutputSummary` 用 `relatedDate`（保留精度）、作者为 `ScholarCard`、分面键为 `type/field/year/institutionId`；旧 `src/data/search.ts` 的类型（`year`、`sourceUrls`）只服务页面 05～10，页面 01～04 不再引用。

客户端统一处理信封解包、错误码（403/404/401/409）、`X-Trace-Id` 透传、401 单次刷新重放与非 GET 的 `X-CSRF-Token`；访问令牌与 CSRF 只驻留内存，不写 localStorage/sessionStorage。页面状态收敛为 `StatePanel`（加载/空态/错误/无权限），检索条件与页码全部落在 URL，刷新与续期后由 URL 还原输入。

页面接入：01 检索支持关键词、类型多选 OR、学科、年份区间、排序、分页与分面计数；02 学者检索按契约 `q` 必填；03 门户按 `panelStatus` 逐板块降级；04 详情消费详情、相关成果与来源完整度，403 整页无权限、404 未找到，`related`/`source-completeness` 失败只降级局部。来源完整度 7 项按组长裁决写入 SPEC-ETL-001 §2.7（SRC-COMP-1）。

验证要求：`npm run typecheck`、`npm run build` 通过；`npm run test --workspace @asp/web -- --run` 通过，并覆盖检索成功/空态/403、门户局部失败、详情 403 与相关成果局部失败；真实接口验收留给 C1-10。
