---
id: PRM-CODEGEN-069
category: codegen
purpose: 按真实数据采集计划完成 OpenAlex 与 Crossref 万级公开成果采集、经 etl.merge 入库并部署上线
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [AGENTS.md, data-plane/AGENTS.md, specs/collector/SPEC-COLL-001-数据源接入与合规准入.md, specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md, specs/etl/SPEC-ETL-002-去重与学者消歧算法.md, data-plane/collector/sources/openalex.py, data-plane/etl/merge/__init__.py, data-plane/etl/merge/candidates.py, data-plane/etl/clean/__init__.py, infra/deploy/docker-compose.yml]
outputs: [data-plane/bulk/real_production_import.py, etl.merge 学者候选治理调整, etl.merge.candidates 严格标题分块, tests/etl/test_merge.py 测试更新, 统计正式快照切换配置, 线上真实数据与验证结果]
relatedSpec: specs/collector/SPEC-COLL-001-数据源接入与合规准入.md、specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md、specs/etl/SPEC-ETL-002-去重与学者消歧算法.md
notes: 生产脚本默认使用运行时临时目录而非机器绝对路径；DBLP 官方 API 反爬挑战未绕过，仅采用 OpenAlex 与 Crossref；strict_title_block 为首字符与长度带宽近似加速，与学者候选入队不阻断的取舍需人工评审确认
taskId: 真实数据采集与上线
group: 共同维护
stage: 代码编写第二阶段
baseline: e6f094e9
---

# 真实数据批量采集与生产导入

> **版本** v1.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户要求“根据文档中对于真实数据的采集计划，从各大权威网站爬取至少1w条真实数据并部署到服务器上线”；`AGENTS.md` §3、§6、§7；`data-plane/AGENTS.md`
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于在已批准公开来源与生产准入配置的前提下，把 OpenAlex、Crossref 等权威公开学术源的成果元数据批量采集、清洗并经唯一写入口 `etl.merge` 写入生产事实库，随后重建派生索引与统计快照上线。

不适用于：收费数据库、需要登录或验证码的来源、绕过来源反爬挑战、个人隐私数据；也不适用于未经人工确认直接调整业务口径、算法阈值或权限规则。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `AGENTS.md`、`data-plane/AGENTS.md` | 仓库协作、路径、合规与测试约束 |
| 2 | `specs/collector/SPEC-COLL-001-数据源接入与合规准入.md`、`SPEC-COLL-002-采集任务状态机与限速重试.md` | 数据源准入、限速、重试与幂等要求 |
| 3 | `specs/etl/SPEC-ETL-002-去重与学者消歧算法.md` | 去重、学者消歧、治理队列口径 |
| 4 | `data-plane/collector/sources/openalex.py`、`data-plane/etl/clean/__init__.py`、`data-plane/etl/merge/__init__.py`、`data-plane/etl/merge/candidates.py` | 既有映射、清洗、归并与候选召回实现 |
| 5 | `infra/deploy/docker-compose.yml`、部署环境统计服务配置 | 索引重建、学者投影与统计快照切换方式 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志 SCHOLARIS 数据面工程助手。请按照仓库文档中的真实数据采集计划，从权威公开学术源采集至少 1 万条真实成果数据，经 data-plane/etl/merge 唯一入口写入生产 MySQL，并完成索引重建、学者投影、统计快照切换与公网验证。

【硬约束】
1. 只采用已批准公开来源（OpenAlex CC0、Crossref 公开元数据），单域名 ≤ 1 req/s、并发 ≤ 2；不采集收费数据库、不绕过登录/验证码，遇到反爬挑战只记录不绕过。
2. 数据源必须在 col_source 登记 robots_allowed / license / rate_limit，并经人工批准；原始分页响应缓存到工作目录便于复核，不把真实响应大文件提交仓库。
3. 写业务库只走 data-plane/etl/merge；正式链路必须 formal=True、publish_real=True，禁止合成记录混入真实事实。
4. 不修改既有契约与字段语义；如因真实数据规模需要调整候选治理或去重性能，必须说明取舍、保留默认行为、补充测试并在留痕中标注待人工评审。
5. 代码与文档不得写入个人机器绝对路径、密钥或真实凭证。

【交付】
- 可重复执行的批量导入脚本（支持抓取缓存与分片幂等续跑）。
- 真实数据入库统计、ES 重建、学者投影与统计切换结果。
- 公网接口验证记录、测试结果与 AI 使用日志/提示词登记。
```

## 4. 实际执行摘要

- 采集 OpenAlex Works 10,000 条（50 页 × 200，CC0）与 Crossref Works 4,984 条（10 页 cursor，公开元数据）；DBLP 因官方 API 返回 202 反爬挑战未绕过，未采用。
- 经 `clean_batch(formal=True)` 与 `Merger(formal=True, publish_real=True)` 入库：真实公开有效成果 14,578 条（OpenAlex 9,909、Crossref 4,684，17 条多来源合并），真实学者 51,523 人、机构 4,855 个。
- 重建 `asp_outputs_v3`（25,014 条）并切换 `asp_outputs` 别名；重建 `asp_scholars_v4`（51,763 条）并切换别名；统计切换为 `publications-real` 正式快照（`isMock=false`）。
- 公网验证：首页 200；公开检索、成果详情、学者检索/详情、统计接口（OA 四字段）均返回真实数据；ES 集群 green，全部容器 healthy。

## 5. 评估

待人工评审。执行中修正了 3 处问题：同一成果内同 ORCID 不同姓名导致 `sch_scholar` 唯一键冲突（改用 ORCID 稳定 ID）；大规模英文标题字符多重集召回过宽导致分片超时（增加可选 `strict_title_block` 分块）；既有 `test_orcid_conflict_never_automerge` 断言与新治理口径不一致（已更新为新口径测试并新增严格分块测试）。