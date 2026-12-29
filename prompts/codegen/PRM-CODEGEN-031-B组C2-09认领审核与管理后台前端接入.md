---
id: PRM-CODEGEN-031
category: codegen
purpose: 在代码第二阶段 B 组独立分支上把认领、审核、采集、治理、审计与权限页面从原型接入真实接口
version: "1.0.0"
model: "deepseek-flash (DeepSeek Harness)"
owner: 刘正阳
created: "2026-12-19"
lastEvaluated: "2026-12-19"
effectScore: 4
inputs: [共享任务台账 C2-09, docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md, contracts/openapi/scholar.openapi.yaml, contracts/openapi/admin.openapi.yaml, contracts/openapi/common.openapi.yaml, specs/portal/SPEC-PORT-001-门户认领与审核流程.md, specs/admin/SPEC-ADM-001-数据治理与审计.md, docs/05-构件设计/ui/pages/05-认领申请页.md, docs/05-构件设计/ui/pages/08-管理后台-认领审核.md, docs/05-构件设计/ui/pages/07-管理后台-采集任务管理.md, docs/05-构件设计/ui/pages/09-管理后台-消歧工作台.md, docs/05-构件设计/ui/pages/10-管理后台-审计日志.md, services/scholar-service/examples, services/admin-service/examples]
outputs: [apps/web/src/api/contract.ts, apps/web/src/api/client.ts, apps/web/src/api/labels.ts, apps/web/src/components/EvidenceUploader.vue, apps/web/src/views/ClaimView.vue, apps/web/src/views/ClaimStatusView.vue, apps/web/src/views/ReviewView.vue, apps/web/src/views/CollectionView.vue, apps/web/src/views/GovernanceView.vue, apps/web/src/views/AuditView.vue, apps/web/src/views/AccessView.vue, apps/web/src/__tests__/claim-admin-views.spec.ts, apps/web/README.md, docs/06-测试/C2-09认领审核与管理后台前端接入测试报告.md, docs/10-过程记录/交接/C2-09-20261219-交接.md]
relatedSpec: specs/portal/SPEC-PORT-001-门户认领与审核流程.md、specs/admin/SPEC-ADM-001-数据治理与审计.md、specs/security/SPEC-SEC-001-认证鉴权与权限模型.md
notes: 不修改契约与后端；只经网关请求 /api/v1/**。上传、补件、申诉、审核、采集动作、治理执行与权限变更遵循服务端权限、版本和幂等规则；错误按 401/403/409/413/415/422 分开，不能用假数据替代纳入后续实施范围接口。
taskId: "C2-09"
group: "B"
stage: "代码编写第二阶段"
baseline: "62f2c3f"
---

# B 组 C2-09 认领、审核与管理后台前端接入

在独立分支 `feature/frontend/c2-09-claim-admin`（基线 `group-b/stage2-code` @ `62f2c3f`，已包含 C1-07、C1-08、C1-09 与 C2-07）上，把七个页面从静态原型接入真实接口。

## 任务

1. `ClaimView`：真实上传材料（`POST /api/v1/claim-evidence`，multipart，单件 5 MB、合计 20 MB、PDF/JPG/PNG 与服务端签名校验）、填写申请快照并提交 `POST /api/v1/claims`；支持 `scholarId` 与 `previousApplicationId` 查询、空材料进入待补件、幂等键与 401/409/422 错误。
2. `ClaimStatusView`：读取本人申请列表与详情、材料受控读取、原单补件 `POST /api/v1/claims/{id}/evidence`（最终材料列表 + 版本）与申诉 `POST /api/v1/claims/{id}/appeals`（新未绑定材料 + 版本）、本人申诉列表。
3. `ReviewView`：待审核队列与详情、三项核对（清晰/有效/一致）与人工审核 `POST /api/v1/admin/claims/{id}/review`；申诉审核队列与 `POST /api/v1/admin/claim-appeals/{id}/review`；403 自审/越权与 409 版本冲突、重复提交处理。
4. `CollectionView`：六态任务列表与分页、任务详情、来源登记读取与准入校验、`POST /api/v1/admin/collection/tasks` 新建（202 受理）、`POST /api/v1/admin/collection/tasks/{id}/actions` 停止/重开（版本 + 幂等键 + 回执）；采集与下游就绪分开展示。
5. `GovernanceView`：治理队列与状态过滤、依据展示、`POST /api/v1/admin/governance/{id}/preview` 影响预览、`POST /api/v1/admin/governance/{id}/execute` 执行（previewId + 版本 + 幂等键）并展示预览与执行影响对照。
6. `AuditView`：按 traceId/actorId/objectType/objectId/result/from/to 过滤并分页，展示脱敏前后值。
7. `AccessView`：四类逻辑权限说明与 `POST /api/v1/admin/accounts/{id}/permissions/grant|revoke` 授予/撤销（幂等键、403/404/409 处理）。

## 约束

- 不改后端权限模型、不改契约/SPEC/DDL，不直连数据库/ES/MQ，不用假数据替代纳入后续实施范围接口。
- 所有写操作按契约携带 `Idempotency-Key` 与当前版本；提交中禁用按钮，成功后刷新或更新本地状态，409 显示冲突与 traceId。
- 组件复用 `ActionButton`、`StatePanel` 与现有样式类；保留中文职责注释；表单输入与 URL 参数可复现。
- 验证：`npm run typecheck`、`npm run build`、`npm run test --workspace @asp/web -- --run`、`npm run check:docs`、`git diff --check`。
- 未连接真实网关与中间件的联合调留给 C2-10，本任务以固定 HTTP 响应、组件测试与构建结果作为证据。
