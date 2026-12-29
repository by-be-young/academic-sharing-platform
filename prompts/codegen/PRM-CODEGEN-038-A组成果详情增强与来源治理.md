---
id: PRM-CODEGEN-038
category: codegen
purpose: 在 A 组二阶段 output-service 基线上实现成果详情四项增强接口及页面04响应样例
version: 1.0.1
model: 按工具类别记录模型标识
owner: 雷俊杰
reviewer: 吴昌骏
reviewStatus: 已通过
created: 2026-12-17
lastEvaluated: 2026-12-17
effectScore: 4/5（Agent自评）
inputs: [AGENTS.md, docs/项目现状与开发导航.md, specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md, specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md, contracts/openapi/output.openapi.yaml, services/output-service]
outputs: [output-service 四项接口实现, TF-IDF Top10 与来源完整度测试, 页面04响应样例, AI日志与交接单]
relatedSpec: specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md; specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md
notes: 相关结果不足两条时沿用冻结契约以 items:[] 表示 no_related；来源完整度展示规则版本且页面明示不是质量评分；不改 OpenAPI、SPEC 或 DDL。
taskId: C2-06
group: A
stage: 二阶段
baseline: 03dd2b9143351077b1cae8e14ab4bfd32e652584
---

# A 组成果详情增强与来源治理

> **版本** v1.0.1　|　**日期** 2026-12-17　|　**负责人** 雷俊杰　|　**评审状态** 已通过：雷俊杰在本会话确认完成人工检查并授权提交推送；非作者复核随阶段 PR 执行
> **上游依据**：任务 C2-06、SPEC-STAT-001 R10、SPEC-ETL-001 §2.7、output.openapi.yaml
> **下游文档**：`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

在 A 组二阶段基线上，把 output-service 的 `getRelatedOutputs`、`getOutputSupplement`、`getSourceCompleteness`、`submitOutputCorrection` 从占位实现补齐为可验证的真实实现。保持冻结契约字段和展现→服务→存储分层；不用于修改 OpenAPI、SPEC 或数据库表结构。

## 2. 上下文注入

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `AGENTS.md`、`docs/项目现状与开发导航.md` | 确定分支、交付留痕和验证边界 |
| 2 | `specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md` | 取得 TF-IDF、Top10、排除自身和 no_related 规则 |
| 3 | `specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md` | 取得 SRC-COMP-1 七项缺失字段及来源口径 |
| 4 | `contracts/openapi/output.openapi.yaml` | 保持四项 operationId、信封与字段冻结 |
| 5 | `services/output-service` 与 `data-plane/etl/index/references.py` | 对齐既有存储适配器、纠错写入和公开来源快照 |

## 3. 提示词正文

```text
我的任务编号为 C2-06，任务名称为成果详情增强与来源治理，责任人为雷俊杰。
请在 A 组二阶段基线实现 output-service 的四项接口：
1. getRelatedOutputs：依据公开标题、关键词和领域做 TF-IDF 余弦相似度，排除自身，稳定同分排序，返回 Top10；不足两条正相关结果按冻结契约返回 items:[] 表示 no_related。
2. getOutputSupplement：从已存储摘要/来源读取补充说明，区分问题与贡献，返回 generated 标记和可追溯的公开来源链接。
3. getSourceCompleteness：按 SRC-COMP-1 返回 sourceCount、registeredSourceCount、missingFields、ruleVersion；仅年份日期不算缺失；页面和文档明确完整度不是质量评分。
4. submitOutputCorrection：校验成果公开状态，持久化纠错描述和来源引用，使用现有表和审计日志实现同主体/操作/键/载荷幂等重放与冲突。
补齐无相关、缺失来源、仅年份、规则版本变化和纠错边界测试，并提供页面04响应样例。
保持契约字段、分层、UTC与公开来源过滤，不修改 OpenAPI、SPEC 或 DDL。完成后登记提示词、AI 日志和交接单，记录真实命令和结果，未人工评审处标为已提交评审。
```

## 4. 输出格式要求

本会话接续指令：

```text
我已完成人工检查，请帮我提交并推送，并解决签出git树的问题
请帮我合并至a组基线
```

提交 Java application/domain/infrastructure 实现、数据面公开来源快照改动、相关单测、`services/output-service/04-responses.json`、页面04说明及过程留痕。列出每个文件的用途、对应规则和可复现验证命令。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 规则或契约字段需要变化 | 由接口/规则负责人确认；本任务保持冻结字段 |
| DDL 或跨服务写入需要变化 | 逐行审查；本任务不新增迁移 |
| 新增提示词、AI日志、交接单 | 人工先评审，评审状态通过后才可合入阶段分支 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 将完整度当质量评分 | 返回排名、分数或质量结论 | 只返回三项计数、缺失字段和规则版本，并在页面明示用途 |
| 让私有来源进入公开响应 | 内部对象键或未批准来源出现在 links/sources | 通过公开 URL 和发布快照过滤 |
| 冷启动随机推荐 | 不足两条结果仍填充候选 | TF-IDF 只保留正相关，结果少于两项返回空 items |
| 只在应用内做纠错幂等 | 并发请求生成多张受理单 | 在现有 MySQL 连接上用同范围 advisory lock + 审计回执恢复 |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 2026-12-17 | 四项接口、边界测试和页面样例 | 本轮无人工作区代码修正 | 4/5（Agent自评） | 最新 A 组二阶段基线 output-service 19 项：18 通过、1 项 MySQL 专属跳过；commons 5 项和 Python 来源快照 1 项通过；真实 MySQL 提交联调待补 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-12-17 | 雷俊杰 | v1.0.1：记录人工检查与提交推送授权；纠正测试计数并补充纠错幂等匹配回归证据 |
| 2026-12-17 | 雷俊杰 | 记录继续通过 PR 合入 A 组二阶段基线的授权，沿用已通过的实现和验证证据 |
