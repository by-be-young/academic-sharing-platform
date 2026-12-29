---
id: PRM-CODEGEN-009
category: codegen
purpose: "依据过渡阶段 T-02 分工、T-01 契约与 SPEC，把 29 表数据库补齐到 36 表，生成 MySQL 8.0 全量基线迁移并同步字段字典与设计文档"
version: "1.0.0"
model: "DeepSeek（会话内实际使用模型标识未由工具提供）"
owner: 刘正阳
created: "2026-11-26"
lastEvaluated: 待评估
effectScore: 待评估
inputs: ["docs/00-课程要求/04-代码编写/01-过渡阶段分工安排.md §T-02", "contracts/openapi/*.openapi.yaml", "contracts/schemas 与 contracts/events", "docs/05-构件设计/database/schema.sql", "相关 SPEC（PORT/COLL/ETL/INN/STAT）"]
outputs: ["docs/05-构件设计/database/schema.sql", "docs/05-构件设计/database/schema.dbml", "docs/05-构件设计/database/MySQL字段字典.md", "infra/db/migration/V1__baseline.sql", "docs/05-构件设计/database/DDL验证记录.md"]
relatedSpec: "specs/portal/SPEC-PORT-001；specs/collector/SPEC-COLL-001/002；specs/etl/SPEC-ETL-001/002；specs/innovation/SPEC-INN-001；specs/stats/SPEC-STAT-001"
notes: |
  失效模式①：为凑表数或让迁移通过而删契约字段。禁止；契约字段必须逐一有表列来源，派生字段显式标注「派生/不落库」。
  失效模式②：手工维护两份 DDL（schema.sql 与迁移脚本），导致漂移。迁移脚本必须由 schema.sql 同源生成。
  失效模式③：把「建表成功」当成迁移验证完成。必须记录表/字段/索引/外键/ENUM 的声明口径与实际口径两套数字，并列出失败项。
  失效模式④：沿用旧 24 表脚本当基线。T-02 明确禁止。
taskId: TASK-transition-002
group: B
stage: 过渡阶段（T-02 数据库补齐与迁移）
baseline: cb0d02b
---

# 数据库补齐与 MySQL 迁移

> **版本** v1.0　|　**日期** 2026-11-26　|　**负责人** 刘正阳（B-3）　|　**评审状态** 已提交评审（历史）
> **上游依据**：`docs/00-课程要求/04-代码编写/01-过渡阶段分工安排.md` §T-02；`contracts/openapi/` v1.0；数据库设计说明书 v1.0
> **下游文档**：`prompts/README.md` 资产清单；`docs/05-构件设计/database/`

## 1. 使用场景

**用**：按已定稿的接口契约与规范，把一个既有多表数据库基线补齐到目标表数，并产出可直接执行的 MySQL 8.0 全量迁移脚本与逐项验证记录。

**不用**：决定业务口径（表数、权限码、状态机取值由分工文档与契约给定，不由生成者裁定）；不经审查直接改线上库。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/00-课程要求/04-代码编写/01-过渡阶段分工安排.md` §T-02 | 唯一的表数、新增表名单与逐表字段动作来源 |
| 2 | `contracts/openapi/*.openapi.yaml` 中与本次表相关的 Schema | 每个响应字段都要能追到表列；状态/枚举取值以契约为准 |
| 3 | 现有 `schema.sql`、`schema.dbml`、`MySQL字段字典.md` | 既有约束（生成列、复合外键、CHECK）不能丢 |
| 4 | 相关 SPEC | 字节上限、保留期、审核前置条件等业务约束的条款来源 |

## 3. 输出规格

1. `schema.sql`：目标表数的完整 DDL，含主键、唯一键、索引、外键、CHECK、ENUM、列注释；不建分工文档排除的表。
2. `infra/db/migration/V1__baseline.sql`：与 `schema.sql` 同源生成，带来源与执行说明头注释。
3. `schema.dbml`、`MySQL字段字典.md`：与 DDL 逐列同步；纯派生字段标注「派生/不落库」。
4. `DDL验证记录.md`：执行环境、命令、退出码、声明口径与实际口径的表/字段/索引/外键/ENUM 计数、功能用例、差异项与闭环结论。

## 4. 硬约束

- 不为通过验证删除契约字段；派生字段必须注明来源与计算方式。
- 表内的跨行约束（如单申请材料累计上限）无法用 CHECK 表达时，写明由服务事务校验，不假装数据库已保证。
- 状态枚举以契约 description 为准；契约与分工文档措辞冲突时，以更具体的契约说明为准并在验证记录登记理由。
- 迁移脚本不与 `schema.sql` 分叉维护。
- 未在 MySQL 8.0 隔离实例实跑通过，不得写「已完成」。

## 5. 验收对照

| 验收项 | 判定方式 |
| --- | --- |
| 表数达标且排除表不存在 | `information_schema.tables` 计数 + 排除表断言 |
| 每个契约响应字段有表列来源 | 字段→表列矩阵逐行核对 |
| 状态/枚举与契约一致 | ENUM 取值逐项比对 |
| 迁移 0 错误 | 实跑退出码与错误输出 |
| 文档与 DDL 同步 | 表/列/外键/ENUM 计数三方一致 |

## 6. 已知失效模式

见首部 YAML `notes`。
