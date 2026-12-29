---
id: PRM-CODEGEN-075
category: codegen
purpose: 收口真实数据导入绕过 etl.merge 直写业务表的边界违规，并把契约边界测试纳入 CI 门禁
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [AGENTS.md, data-plane/AGENTS.md, data-plane/etl/merge, data-plane/bulk/real_production_import.py, tests/contract/test_c211_boundaries.py, .github/workflows/stage2.yml]
outputs: [data-plane/etl/merge/reference.py, tests/etl/test_reference.py, 契约边界测试恢复通过, CI 数据面步骤增加 tests/contract]
relatedSpec: specs/etl/SPEC-ETL-002-去重与学者消歧算法.md
notes: 仅迁移 sch_field 与 sch_institution 的登记语句到 etl.merge 新模块，保持事务与幂等语义不变；未改表结构、清洗阈值与真实导入流程
taskId: 文档一致性修复：数据面写入边界
group: 共同维护
stage: 代码编写第二阶段
baseline: 7e7f0573
---

# 数据面参考数据写入收口与契约测试门禁

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户要求检查代码是否满足文档后，按审计结论先修 P0——数据面绕过 `data-plane/etl/merge` 写 `sch_field`、`sch_institution`，且 `tests/contract` 未被 CI 执行
> **下游文档**：`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于修复真实数据批量导入脚本直接 INSERT 领域字典与机构别名导致违反“数据面写业务库唯一入口 `data-plane/etl/merge`”的问题，并让边界契约测试进入持续集成门禁。

## 2. 提示词正文

```text
按审计结论修复 P0：
1. 将 data-plane/bulk/real_production_import.py 中 prepare_reference 对 sch_field、sch_institution 的 INSERT 迁入 data-plane/etl/merge 新模块，保持原有判重、事务与 MySQL/SQLite 分支语义。
2. 批量导入脚本只调用 etl.merge 提供的登记入口，不再包含业务表写语句。
3. 补充单元测试覆盖幂等登记与脚本无直写；在 CI 的数据面测试步骤加入 tests/contract，复跑契约边界测试与全部离线测试。
```

## 3. 边界与验证

- 表结构、清洗/去重阈值、真实数据导入流程与外部请求行为不变。
- `pytest tests/contract tests/etl/test_reference.py`：16 项通过（含 `test_data_plane_business_writes_only_in_merge`）。
- CI 同范围 `pytest tests/unit tests/etl tests/events tests/collector tests/bulk tests/contract`：227 通过、8 跳过。
- 未改数据库迁移、契约文件与前端；未重新部署线上环境。
