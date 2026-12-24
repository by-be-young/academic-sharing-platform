---
id: PRM-TEST-009
category: test
purpose: 补齐 C2-05 真实数据库、字段往返、故障回滚、网关浏览器、缓存完善度及契约测试
version: 1.0.0
model: Codex / GPT-6
owner: 雷俊杰
reviewer: 吴昌骏
reviewStatus: 已通过
created: 2026-12-16
lastEvaluated: 2026-12-17
effectScore: 4
inputs: [SPEC-PORT-001, scholar.openapi.yaml, C2-05现有实现与测试]
outputs: [补充测试, 必要缺陷修复, 实际验证记录]
relatedSpec: specs/portal/SPEC-PORT-001-门户认领与审核流程.md
notes: Agent自评4分；补齐MySQL字段往返、回滚与契约检查，真实网关/ES联调受Docker CLI不可用限制；吴昌骏于2026-12-23审核通过。
---

版本说明 v1.0.0，2026-12-16，吴昌骏，登记 C2-05 补测实际指令。

## 实际任务提示词

用户在核对缺失测试后要求“请帮我完成这些测试”。范围包括真实 MySQL 集成、四类成果完整字段往返、审计和幂等故障回滚、真实账号经网关与浏览器操作页面 03、缓存与完善度边界、六项操作及 JSON 样例的冻结契约校验。

## 执行约束

沿用 codex/c2-05-scholar-portal 工作区及原任务两项已确认决定，保留现有改动。复用现有夹具和测试工具，发现任务范围内缺陷时修复。真实环境使用临时合成数据与隔离实例，测试凭据仅存于运行进程。验证 Maven、前端测试、类型检查、构建、契约校验与文档门禁，逐项记录实际结果和环境阻塞。新增业务规则或契约、DDL 取舍按仓库人工决策规则处理。
