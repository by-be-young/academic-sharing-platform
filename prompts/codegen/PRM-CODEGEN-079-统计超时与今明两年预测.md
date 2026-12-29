---
id: PRM-CODEGEN-079
category: codegen
purpose: 修复领域统计超时和旧图残留，按当前 UTC 年递推预测今明两年，更新口径并部署
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md, contracts/openapi/stats.openapi.yaml, services/stats-service, apps/web/src/views/StatsTrendsView.vue]
outputs: [统计服务与页面修复, 回归测试, 口径文档, 公网验证记录]
relatedSpec: specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md
notes: 使用流式校验与单卷缓存，保留原 MAE 门槛，按用户选择递推预测
taskId: 统计超时与今明两年预测
group: 共同维护
stage: 代码编写第二阶段
baseline: 79506fbd
---

# 统计超时与今明两年预测

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户三张截图、SPEC-STAT-001 R9、统计接口契约
> **下游文档**：统计服务 README、页面 06、AI 使用日志、效果评估记录

## 实际提示词

修复bug，部署到公网

同时，预测时采用当前日期，对今年和明年的数据进行预测。（因为今明两年的数据当然不完整）同步修改文档的口径

确认选择：递推三期均值，明年用前两年实绩和今年预测值求均值

## 范围与验证

按截图复现 OA-SOC 不限年份趋势与预测超时、500 和错误时残留旧图。保留 MAE 门槛、快照校验、接口结构，排除未完成年度。发布统计服务与页面，隔离其他在途工作，用 Maven、前端测试与构建、文档检查和公网请求验证。

## 现场诊断补充

统计发布卷约 19 GiB，根分区剩余约 21 GiB，连续三份 109 MiB 快照的统计内容重复。补查 `data-plane/etl/stats_snapshot.py`、`tests/etl/test_f101_stats.py` 与 `tests/e2e/test_c2_01_stats.py`，验证相同事实复用、变化重发和损坏恢复。发布器隔离更新，不删除现有快照。

补充提问：“等会，数据量怎么只剩20w真实数据了？是你干的吗？不是就继续。”只读比对统计发布卷、MySQL 分类计数和检索索引别名。
