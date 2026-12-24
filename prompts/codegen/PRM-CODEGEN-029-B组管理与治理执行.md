---
id: PRM-CODEGEN-029
category: codegen
purpose: C2-07 权限授撤、治理执行与审计归档
version: 1.0.0
model: Codex
owner: 邹恒洲
created: 2026-12-16
lastEvaluated: 2026-12-16
effectScore: 4
inputs: [SPEC-ADM-001, admin.openapi.yaml, C1-09]
outputs: [admin-service, etl/merge, 验收记录]
relatedSpec: specs/admin/SPEC-ADM-001-数据治理与审计.md
notes: 校验预览与真实写入的差异，避免把管理状态变化当成事实变更
taskId: C2-07
group: B
stage: 代码编写第二阶段
baseline: b104407
---

# 管理权限、治理执行与审计归档

> v1.0 · 2026-12-16 · 邹恒洲

## 任务提示词

先核实 B 组总分支的 C1-09，在独立分支本地实现 C2-07。按管理契约和 SPEC-ADM-001 实现四种权限授撤、预览、执行、回退、脱敏与可配置归档。按确认方案，由 ETL merge 接收内部治理命令，纠错仅使用已确认的结构化补丁。禁止修改历史审计或将模拟执行标为真实。对比执行前后业务事实、核对差异，覆盖预览失效、拒绝重复执行和权限限制，提交页面 09、10 样例和可复现测试记录。新接口决策需人工确认。
