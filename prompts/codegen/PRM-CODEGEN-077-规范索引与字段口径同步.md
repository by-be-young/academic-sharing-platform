---
id: PRM-CODEGEN-077
category: codegen
purpose: 修复文档一致性审计 P2：同步 specs 索引与各 SPEC 版本/实现测试落点、SPEC-SRCH-001 字段口径、项目现状导航操作数与命令状态、client.ts 乱码注释及 api-client 口径
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [specs, docs/项目现状与开发导航.md, apps/web/src/api/client.ts, contracts/README.md, apps/README.md, apps/AGENTS.md, AGENTS.md]
outputs: [specs/README.md v1.9, SPEC-ETL-001 v0.8, SPEC-ETL-002 v0.6, SPEC-ETL-003 v0.3, SPEC-COLL-001 v0.6, SPEC-COLL-002 v0.6, SPEC-SRCH-001 v0.9, SPEC-PORT-001 v0.11, SPEC-ADM-001 v1.2, SPEC-INN-001 v0.6, SPEC-STAT-001 v0.13, docs/项目现状与开发导航.md v1.36, apps/web/src/api/client.ts 注释修复, contracts/README.md v1.5, apps/README.md, apps/AGENTS.md, AGENTS.md]
relatedSpec: specs/README.md
notes: 只同步文档与代码/测试实际路径及口径，不改契约字段、数据库与业务代码行为；补齐 SPEC-ETL-001/COLL-001/PORT-001/ADM-001/STAT-001/SRCH-001 等历史版本表缺口
taskId: 文档一致性修复：P2 规范索引与字段口径同步
group: 共同维护
stage: 代码编写第二阶段
baseline: 7e7f0573
---

# 规范索引与字段口径同步（文档一致性 P2）

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户要求检查代码是否满足文档，并确认修复 P2：`specs/README.md` 规范清单与对应关系表的过期状态/失效测试路径、`docs/项目现状与开发导航.md` 操作数与命令状态、SPEC-SRCH-001 §2.2 I 索引字段口径、`apps/web/src/api/client.ts` 乱码注释、api-client 生成口径与实现不一致
> **下游文档**：`specs/README.md` v1.9、各 SPEC 及 `contracts/README.md` v1.5、`apps/README.md`、`apps/AGENTS.md`、`AGENTS.md`、`docs/项目现状与开发导航.md` v1.36、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于在 P0（数据面写入收口与契约测试门禁）、P1（SPEC-SRCH-002 相关性打分落地）完成后，清除文档与代码/测试之间剩余的索引、路径、字段名和客户端生成口径不一致，使规范索引、状态与测试路径可按仓库实际文件复核。

## 2. 提示词正文

```text
P2：按代码与测试实际落点修复文档一致性——
1. specs/README.md 规范清单与规范—代码—测试对应关系表：更新 ETL-001/002/003、COLL-001/002、SRCH-001、SRCH-002、PORT-001、ADM-001、INN-001、STAT-001 的当前版本、实现状态与真实代码/测试路径，清除“规划/未验收”旧状态和不存在的测试路径，修复表格空行，追加版本与修订记录。
2. 各 SPEC 文首元信息与修订历史同步实际实现路径与版本，补齐缺失的历史版本行；SPEC-SRCH-001 §2.2 I 字段名对齐索引模板：摘要为 abstract，来源完整度由 source_ids 响应期派生 sourceCount/sourceCompleteness，分面用 publish_year，排序用 publish_date 与 output_id。
3. docs/项目现状与开发导航.md：54 个业务操作改为 55；mvn verify、check:docs、前端 Vitest 状态改为已实现实际状态；追加版本记录。
4. apps/web/src/api/client.ts 修复 9 处乱码中文注释；contracts/README.md、apps/README.md、apps/AGENTS.md、AGENTS.md 统一客户端口径：经网关访问、client.ts 薄封装、contract.ts 按契约维护类型，api-client 包预留未生成，不再宣称已生成。
5. 不改契约字段、数据库与业务代码行为；登记提示词与 AI 使用日志，运行 check:docs、Python 同范围回归与前端类型/单测验证。
```

## 3. 边界与验证

- 只修改文档与 `client.ts` 注释文本；不改接口路径、契约 Schema、DDL 或业务逻辑。
- 规范版本按各文件修订流程递增并在修订记录留痕；历史评审结论保持原日期与原署名。
- 验证以 `npm run check:docs`（0 问题）、Python 离线回归（230 通过、10 跳过；`etl.clean` 行覆盖 100.00%、`etl.disambig` 100.00%）、前端 `npm run typecheck` 与 `npm run test --workspace @asp/web` 为准；未重新执行依赖 Docker 的集成/E2E。
