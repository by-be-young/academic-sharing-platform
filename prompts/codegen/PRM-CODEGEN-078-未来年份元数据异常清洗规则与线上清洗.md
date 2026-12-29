---
id: PRM-CODEGEN-078
category: codegen
purpose: 按用户确认新增 SPEC-ETL-001 R12 日期年份可信上限（来源年份 > 处理时刻 UTC 年 + 1 按 implausible_date 丢弃），补充 etl.merge 下架维护与测试，并清洗线上 2028–2203 年异常成果
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md, data-plane/etl/clean/__init__.py, data-plane/etl/merge/repair.py, tests/unit/etl/test_clean.py, tests/unit/etl/test_repair.py]
outputs: [etl.clean year_plausible/max_plausible_year, R12 规则与 implausible_date 拒绝原因, etl.merge.repair.retire_implausible_years, test_repair.py, SPEC-ETL-001 v0.8, 线上 288 条异常年份成果下架与索引/统计/学者投影/参考快照同步]
relatedSpec: specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md
notes: 允许领先当前年 1 年以保留在线优先/预排次年卷期的真实论文（2027 年 9,910 条保持公开）；更远年份判为来源元数据异常；下架仅置 is_public=0 并递增版本，不改来源与关系行
taskId: 未来年份元数据异常清洗规则与线上异常年份数据清洗
group: 共同维护
stage: 代码编写第二阶段
baseline: 3875c24a
---

# 未来年份元数据异常清洗规则与线上清洗

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户确认 2028 年以后的异常年份来自 Crossref 元数据录入错误，要求把“年份超过当前年 + 1 视为元数据异常”的规则加入清洗并清洗数据
> **下游文档**：`specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md` v0.8、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于阻断 Crossref/OpenAlex 等来源中把年份登记成 2081、2100、2203 的元数据错误进入事实库，并清理线上已入库的同类异常成果，继续保留来源真实但领先当前年 1 年的在线优先/预排卷期论文。

## 2. 提示词正文

```text
2028年之后的，是openAlex本来就有错还是我们的问题？
加上这条规则并清洗数据
```

## 3. 边界与验证

- 规则：`etl.clean` 新增 `MAX_FUTURE_YEARS=1`、`max_plausible_year()`、`year_plausible()`；`clean_record`/`clean_batch` 支持显式 `today` 以便测试，默认按处理时刻 UTC 年；年份 > 当前 UTC 年 + 1 的整条记录按 `implausible_date` 丢弃并计数。
- 下架维护：`etl.merge.repair.retire_implausible_years` 将公开异常成果置 `is_public=0`、`version+1`、刷新 `updated_at`，保留来源与关系行；索引投影经 `facts.load` 写为 tombstone，统计快照自然排除。
- 测试：`pytest tests/unit/etl/test_clean.py tests/unit/etl/test_repair.py` 19 项通过；`pytest tests/unit/etl tests/etl tests/bulk` 121 通过、9 跳过（live ES 用例未跑）。
- 线上清洗（ECS）：MySQL `out_output` 中 `related_year>2027` 的公开成果 288 条全部来自 Crossref，下架 288 条、保留 2027 年 9,910 条；ES `asp_outputs_v5` 写入 288 条 tombstone 后 `publish_year>=2028` 计数 0；公网检索 2028+ 返回 0、2027 仍为 9,910；异常 ID 详情不再可读；统计快照自动刷新后 outputs 208,184、>2027 为 0；学者投影重建为 `asp_scholars_v7`（681,964）；`/refs/public.json` 重新发布。
- 未改契约、DDL、前端；未对 2027 年 9,910 条真实论文做处理。