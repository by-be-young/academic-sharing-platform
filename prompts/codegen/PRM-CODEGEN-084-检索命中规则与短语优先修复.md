---
id: PRM-CODEGEN-084
category: codegen
purpose: 修复检索默认 OR 匹配导致完整输入标题命中近全库、目标论文排不进第一页的问题：收紧关键词命中阈值并增加完整短语优先层
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [services/search-service/src/main/java/com/asp/search/infrastructure/search/ElasticsearchOutputIndex.java, apps/web/src/data/methods.ts, specs/search/SPEC-SRCH-002-检索排序与分面规则.md, specs/search/SPEC-SRCH-001-ES索引映射与分词策略.md, docs/05-构件设计/algorithms/其他构件设计说明书.md]
outputs: [ElasticsearchOutputIndex 命中阈值与短语优先层, ElasticsearchOutputIndexTest 用例, SPEC-SRCH-002 v0.9, SPEC-SRCH-001 v0.10, 其他构件设计说明书 v0.6, methods.ts 检索说明, 线上 search 与 web 发布]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 打分公式与权重初值不变；仅收紧文本查询命中阈值（minimum_should_match=3<75%）并增加完整短语优先层（权重取 w1+w2+w3）；短语优先层只用于 title/all/keyword 范围的 relevance 排序
taskId: 检索标题完整输入排不进第一页修复
group: 共同维护
stage: 代码编写第二阶段
baseline: a807d629
---

# 检索命中规则与短语优先修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈在成果档案“标题”范围完整输入 `New monoterpenes from Paeonia lactiflora Pall`，命中 12631 项、目标论文不在第一页，要求修正检索算法
> **下游文档**：`specs/search/SPEC-SRCH-002-检索排序与分面规则.md` v0.9、`specs/search/SPEC-SRCH-001-ES索引映射与分词策略.md` v0.10、`docs/05-构件设计/algorithms/其他构件设计说明书.md` v0.6、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于修复成果检索关键词匹配语义与排序优先级：输入完整标题时，`multi_match` 默认 `operator=or` 使任一常见词（new/from 等）命中的成果全部进入结果集，且 `function_score` 以 `_score/(1+_score)` 归一后文本分差异被压缩，引用量分量压过完整标题命中，目标论文排在大量高引但不相关成果之后。

## 2. 提示词正文

```text
把标题完整输入，结果该论文居然连第一页都不在。说明算法很有问题
```

## 3. 边界与验证

- 命中阈值：`title`、`keyword`、`all` 范围的 `multi_match` 统一加 `minimum_should_match: "3<75%"`（词项数 ≤3 时须全部命中，>3 时至少命中 75% 词项）；作者、机构范围与过滤条件不变。
- 短语优先层：`sort=relevance` 且 `q` 非空时，`function_score` 增加 `filter: match_phrase` 函数（`title`/`all` 取 `title`，`keyword` 取 `keywords_text`，作者/机构范围不设），权重取配置和 `w1+w2+w3`，`score_mode=sum`；基础分严格小于该权重，完整短语命中的成果整体排在未命中者之前。
- 打分公式、权重初值、分面、分页、游标与认领状态语义不变；契约与 ES 映射未改。
- 验证：search-service 单测；真实线上 ES 复核完整标题、局部标题、中文标题、常见词与综合范围查询；公网接口与页面复核；`npm run check:docs`、`mvnw` 构建。