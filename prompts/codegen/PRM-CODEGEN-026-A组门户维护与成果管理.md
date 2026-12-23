---
id: PRM-CODEGEN-026
category: codegen
purpose: C2-05 六项门户与成果维护操作、权限版本审计测试及页面03响应样例
version: 1.0.0
model: Codex / GPT-6
owner: 雷俊杰
reviewer: 吴昌骏
reviewStatus: 未评审
created: 2026-12-16
lastEvaluated: 2026-12-16
effectScore: 3
inputs: [SPEC-PORT-001, scholar.openapi.yaml, scholar-service写入骨架]
outputs: [scholar-service实现与测试, 页面03响应样例, 门户维护入口]
relatedSpec: specs/portal/SPEC-PORT-001-门户认领与审核流程.md
notes: Agent自评3分，服务和前端回归通过，期间修正错误映射、来源复用及拒绝审计；真实MySQL联调待环境就绪，人工评审待完成。
---

版本说明 v1.0.0，2026-12-16，吴昌骏，登记 C2-05 实际指令。

## 实际任务提示词

我的任务编号为 C2-05，任务名称为学者门户维护与成果管理。在 scholar-service 写入骨架上实现 updateScholarPortal、createOutput、updateOutput、unlinkScholarOutput、setPortalVisibility、getPortalCompleteness 六项操作，保证对象权限、版本号与乐观锁、审计、可见性两类对象整体控制，补齐 03 门户维护入口。主要交付物为六项操作实现、权限版本冲突与审计测试、页面 03 响应样例。六项 operationId 按契约可调用，非本人或无权限返回 403，版本冲突返回 409，可见性仅两类对象整体生效，完善度可列举且不展示排名或评分。在 A 组二阶段基线上新建分支完成任务。

## 执行约束

基线 group-a/stage2-code 的 b104407，A 组代码编写第二阶段。依赖 scholar 契约、SPEC-PORT-001、SPEC-INN-001 及现有认领授权和门户读写实现。修改 scholar-service、页面 03 维护入口和必要留痕。复用当前分层与测试夹具，通过 Maven、前端测试、类型检查、构建和文档门禁验证。按 SPEC 的门户展示信息与认领材料整体可见性实施。留痕请先评审。

## 本次用户确认

- 允许沿用现有骨架，在同一事务写成果与审计。
- 可见性沿用契约中的门户展示信息与认领材料两类。
- 自动审批服务恢复后继续最终验证。

## 效果与失效模式

Agent 自评 3/5。Java 共 40 项通过、1 项 MySQL 专属场景跳过，前端 21 项通过。实现阶段修正了空值审计、HTTP 错误映射、来源证据重复插入和版本拒绝留痕。必须通过真实 HTTP 入口验证权限码与版本行为，并核对可重试请求和共享成果关系。真实 MySQL、ES 与网关联调待环境就绪。
