---
id: PRM-CODEGEN-076
category: codegen
purpose: 按 SPEC-SRCH-002 §2.2 B 落地可配置的相关性打分 function_score（权重、τ、maxCitation 与 version 来自配置）并补静态检查与配置生效测试
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [specs/search/SPEC-SRCH-002-检索排序与分面规则.md, docs/05-构件设计/algorithms/其他构件设计说明书.md, services/search-service, apps/web, infra/deploy/docker-compose.yml]
outputs: [RankingConfig, ElasticsearchOutputIndex 相关性打分, application.yml asp.search.rank 配置段, RankingConfigTest, ElasticsearchOutputIndexTest 打分与配置生效用例, SPEC-SRCH-002 v0.8, 说明书 v0.5, 真实 ES 联调排序复核]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: norm(_score) 取 _score/(1+_score)；max-citation 初值 47418 为 2026-12-29 OpenAlex 2024-01-01 起 article 最大被引数；纯筛选无 q 不启用 function_score 保持既有稳定输出；线上百万索引 P95 未在本机复测
taskId: 文档一致性修复：SPEC-SRCH-002 相关性打分
group: 共同维护
stage: 代码编写第二阶段
baseline: 7e7f0573
---

# 相关性打分按 SPEC 落地与配置化调优

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户要求检查代码是否满足文档后决定 P1 按规范实现：`sort=relevance` 需按 SPEC-SRCH-002 §2.2 B 的 `function_score` 公式组合文本相关性、引用量对数归一与发表时间指数衰减，权重/τ/maxCitation/version 来自配置
> **下游文档**：`specs/search/SPEC-SRCH-002-检索排序与分面规则.md` v0.8、`docs/05-构件设计/algorithms/其他构件设计说明书.md` v0.5、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于把检索服务默认相关性排序从 ES 原始 `_score` 升级为 SPEC-SRCH-002 §2.2 B 规定的 `function_score` 公式，并让权重、时间衰减常数与引用量归一化分母经应用配置加载、可改配置不改代码地改变排序结果。

## 2. 提示词正文

```text
P1 你帮我定：按规范实现 SPEC-SRCH-002 相关性打分——
1. 配置：application.yml 增加 asp.search.rank 段，含 version、w1、w2、w3、tau-days、max-citation，启动时加载，缺键启动失败，可用 ASP_SEARCH_RANK_* 环境变量覆盖；部署编排透传同名环境变量。
2. 打分：sort=relevance 且 q 非空时用 ES function_score（script_score 函数、boost_mode=replace）计算 final = w1·norm(_score) + w2·log1p(citation_count)/log1p(maxCitation) + w3·exp(-Δdays/tau)；缺失引用量或日期分量记 0；仅筛选无 q 时保持纯过滤查询与 output_id 稳定排序。
3. 测试与文档：补权重不硬编码静态检查、配置校验与配置生效测试，用真实 ES 复核默认与改配置两组的排序结果；同步 SPEC-SRCH-002 实现口径版本与构件设计说明书配置键。
```

## 3. 边界与验证

- 保持 citations/recency 主排序键与 `_score` 次排序键、分面、分页、游标与认领状态语义不变。
- `mvnw -pl search-service -am test`：24 项通过，0 失败（新增 `RankingConfigTest` 3 项、`ElasticsearchOutputIndexTest` 2 项）。
- 本地临时 ES（`scholaris/elasticsearch-ik:8.15.3`，asp_outputs 模板 + 5 条样本）联调：默认配置服务返回 `D,E,B,A,C` 与 Python 按公式复算一致；仅改环境变量权重（w1=0.99,w2=0,w3=0.01）重启后返回 `B,E,D,A,C` 与复算一致，排序随配置翻转；纯筛选、相关性翻页与引用量排序正常。
- 未改契约、表结构、前端与数据面；未在线上百万索引复测 P95，未重新部署 ECS。
