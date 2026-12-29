---
id: PRM-CODEGEN-023
category: codegen
purpose: C1-09 A组管理采集与审计最小闭环
version: 1.0.3
model: GPT-6
owner: 雷俊杰
reviewer: 吴昌骏
reviewStatus: 已通过
checkedBy: 雷俊杰
created: 2026-12-07
lastEvaluated: 2026-12-07
effectScore: 4
inputs: [services/admin-service, contracts/openapi/admin.openapi.yaml, contracts/events/scholaris.asyncapi.yaml]
outputs: [管理接口, 回执适配器, 测试, 页面响应样例, 交接]
relatedSpec: specs/admin/SPEC-ADM-001-数据治理与审计.md
notes: 雷俊杰已确认完成本次检查并授权提交推送，留痕评审已通过；审核人吴昌骏，复核记录随 PR 归档。Maven 21项、Python 87项与隔离实进程1项通过，核心应用包行覆盖98.60%。认证/消息替身与文件存储需结合生产集成，治理真实写入依赖命令契约。发现JSON数字节点类型导致重放误拒并修正，Windows测试JVM与临时目录清理问题已修正。
---

版本说明：v1.0.3，2026-12-07，雷俊杰，已确认完成本次检查并授权提交推送，随后授权合入 A 组基线；留痕评审已通过，非作者审核人吴昌骏，复核按团队 PR 流程执行。

## 实际任务提示词

我在本阶段的任务为：管理、采集任务与审计闭环；详情为：实现管理端采集任务创建与回执、治理预览/执行骨架、四类权限码和审计前后值查询，完成越权与预览失效测试；主要交付物为：admin-service 采集任务、治理预览/执行和审计查询接口；数据面六态回执适配器；权限、预览失效、重复执行和审计脱敏测试；页面 07、09、10 响应样例；完成标志为：1) admin-service 的 Maven verify 通过；2) 采集任务创建后能收到状态回执，六态与 resultStatus 不被改写；3) 预览失效、重复执行、越权执行均被拒绝；4) 审计前后值可查，敏感字段已脱敏，保留期口径按 SPEC 返回。
请帮我在a组基线上新开分支，并完成这些任务。

补充指令：本阶段负责人姓名为雷俊杰，审核人按仓库要求登记为吴昌骏。

发布指令：我已完成检查，请帮我提交并推送。

合并指令：请帮我合并至A组基线。

## 执行边界

- 阶段/小组：代码第一阶段 C1-09 / A；基线 `group-a/stage-code@98bb5d263deb78f85a5aa6eff995818c5098e937`。
- 依赖：根及 services/data-plane/docs AGENTS；ADM-001、SEC-001、COLL-001/002、ETL-002；现有 HTTP 与事件契约、页面 07/09/10。
- 写入：admin-service、必要回执适配与对应测试/合成样例、提示词/AI日志/交接/现状导航；不改契约、SPEC、DDL或其他成员业务。
- 验证：Maven `-pl admin-service -am verify`、有关 Python 测试、`npm run check:docs`、`git diff --check`。
- 检查点：身份与治理写入口依赖按实际可用性报告；不把替身测试当作生产联通。雷俊杰已确认完成检查并授权提交推送，审核人吴昌骏，复核记录随 PR 归档。

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-12-07 | 雷俊杰 | 按补充说明中指令更正负责人为雷俊杰、审核人吴昌骏；保留原任务提示词与实际验证结果，提示词升 v1.0.1 |
| 2026-12-07 | 雷俊杰 | 确认完成本次检查，留痕评审已通过并授权提交推送；提示词升 v1.0.2，审核人吴昌骏，复核记录随 PR 归档 |
| 2026-12-07 | 雷俊杰 | 授权按 PR 流程合入 A 组基线 group-a/stage-code；提示词升 v1.0.3，保留非作者审核人吴昌骏，复核按团队 PR 流程执行 及生产集成缺口 |
