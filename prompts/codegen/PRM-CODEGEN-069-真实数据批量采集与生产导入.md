---
id: PRM-CODEGEN-069
category: codegen
purpose: 按真实数据采集计划完成 OpenAlex 与 Crossref 十万级公开成果采集、OpenAlex 26 个二级领域分类回填并部署上线
version: 1.1.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [AGENTS.md, data-plane/AGENTS.md, specs/collector/SPEC-COLL-001-数据源接入与合规准入.md, specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md, specs/etl/SPEC-ETL-002-去重与学者消歧算法.md, data-plane/collector/sources/openalex.py, data-plane/etl/merge/__init__.py, data-plane/etl/merge/candidates.py, data-plane/etl/merge/taxonomy.py, data-plane/bulk/openalex_secondary.py, data-plane/etl/clean/__init__.py, infra/deploy/docker-compose.yml]
outputs: [data-plane/bulk/real_production_import.py, data-plane/bulk/openalex_secondary.py, data-plane/etl/merge/taxonomy.py, data-plane/etl/merge/sqlite.sql, etl.merge 学者候选治理调整, etl.merge.candidates 严格标题分块, tests/etl/test_merge.py, tests/etl/test_taxonomy.py, apps/web/src/api/format.ts 学科标签, 统计正式快照切换配置与堆内存修复, 线上约10万真实数据与二级领域验证结果]
relatedSpec: specs/collector/SPEC-COLL-001-数据源接入与合规准入.md、specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md、specs/etl/SPEC-ETL-002-去重与学者消歧算法.md
notes: 生产脚本默认使用运行时临时目录而非机器绝对路径；DBLP 官方 API 反爬挑战未绕过，仅采用 OpenAlex 与 Crossref；strict_title_block 为首字符与长度带宽近似加速，与学者候选入队不阻断的取舍需人工评审确认；OpenAlex 一级 domain 仅 4 个，二级 field 目录为 26 个，跨源未分类成果保持未分类
taskId: 真实数据采集与上线
group: 共同维护
stage: 代码编写第二阶段
baseline: 3e5d1cf9
---

# 真实数据批量采集与生产导入

> **版本** v1.1　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户要求“根据文档中对于真实数据的采集计划，从各大权威网站爬取至少1w条真实数据并部署到服务器上线”；后续要求“还能继续爬取数据吗？总真实数据达到10w为佳”及“那就先做二级分类和继续采集论文吧”；`AGENTS.md` §3、§6、§7；`data-plane/AGENTS.md`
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

【第二轮追加要求】
在首轮 14,578 条真实公开成果基础上继续扩容至约 10 万条，并补齐 OpenAlex 二级领域分类：新增 26 个 OpenAlex field 二级领域（挂在原有 4 个一级 domain 下）的目录与幂等回填脚本，不改变既有主领域关联；重建成果索引与学者投影、刷新正式统计快照，在 ECS 上完成公网检索、详情与统计接口复测，并同步提示词、AI 使用日志与交付报告。
```

## 4. 实际执行摘要

### 4.1 第一轮：万级真实公开成果上线

- 采集 OpenAlex Works 10,000 条（50 页 × 200，CC0）与 Crossref Works 4,984 条（10 页 cursor，公开元数据）；DBLP 因官方 API 返回 202 反爬挑战未绕过，未采用。
- 经 `clean_batch(formal=True)` 与 `Merger(formal=True, publish_real=True)` 入库：真实公开有效成果 14,578 条（OpenAlex 9,909、Crossref 4,684，17 条多来源合并），真实学者 51,523 人、机构 4,855 个。
- 重建 `asp_outputs_v3`（25,014 条）并切换 `asp_outputs` 别名；重建 `asp_scholars_v4`（51,763 条）并切换别名；统计切换为 `publications-real` 正式快照（`isMock=false`）。
- 公网验证：首页 200；公开检索、成果详情、学者检索/详情、统计接口（OA 四字段）均返回真实数据；ES 集群 green，全部容器 healthy。

### 4.2 第二轮：十万级真实成果扩容与 OpenAlex 二级领域分类

- 复用 ECS 已缓存的 OpenAlex 500 页（100,000 条）与 Crossref 10 页（4,984 条），按分片回执续跑剩余分片；最终全库成果 113,335 条，其中真实公开有效成果 102,899 条（OpenAlex 98,243、Crossref 4,684，全部为 paper），真实学者 311,220 人、机构表关系 250,203 条；本轮 merge 统计 raw/cleaned=67,994、created=66,635、updated=29、governance=1,330、notices=6,158。
- 新增 `data-plane/etl/merge/taxonomy.py`：按 OpenAlex 官方 field id 映射 `OA-F11`～`OA-F36` 共 26 个二级领域代码与中文名，挂到原 4 个一级领域 `OA-LIFE`、`OA-PHYS`、`OA-HEALTH`、`OA-SOC` 下（`sch_field.depth=2`、`parent_id` 指向一级领域）；为避免分面重复显示，`OA-F33` 名称定为“社会科学（二级）”。
- 新增 `data-plane/bulk/openalex_secondary.py`：从缓存 raw 的 `primary_topic.field`（回退 `topics[0].field`）解析二级代码，调用 `etl.merge.taxonomy.enrich_secondary_fields` 幂等补 `out_output_field` 非主关联，不改既有主领域；`real_production_import.py` 在 merge 后自动执行回填。
- 线下/线上核对：`out_output_field` 共 206,249 条（主关联 108,342、非主关联 97,907）；OpenAlex 真实成果 98,243 条中 97,906 条有二级分类（99.66%），层级错误 `BAD_HIERARCHY=0`；26 个二级领域均有成果，最高为 OA-F33 18,336、OA-F27 14,777、OA-F12 9,568、OA-F22 9,058、OA-F11 6,177；未分类真实成果 4,993 条主要来自无 subject 的 Crossref。
- 派生数据重建：ES 成果索引 `asp_outputs_v4`（113,335 条）全量重建并切换 `asp_outputs` 别名，公开参考快照同步发布；统计快照切换到包含二级领域的 `publications-real`，`stats` 服务堆内存调到 `-Xmx1g` 并固定真实快照目录，公网 `GET /api/v1/stats/overview?field=OA-F17` 返回 `isMock=false`、`effectiveOutputs=4930`、`scholars=14169`、`institutions=2767`；学者投影 `asp_scholars_v5`（311,460 条）完成后已切换 `asp_scholars` 别名。
- 公网复测：首页 200；`GET /api/v1/search/outputs?yearFrom=1&size=1&facets=field` 返回 `total=113230`、39 个学科分面（含 26 个二级领域），其中 OA-F17=4,930、OA-F27=14,777、OA-F33=18,336、OA-PHYS=28,583、UNCLASSIFIED=4,993；按字段筛选 OA-F17/OA-F27/OA-F33/OA-PHYS/OA-LIFE 均 200，返回 total 与分面一致，分面显示 `OA-F17` 与一级 `OA-PHYS` 均为 4,930；`GET /api/v1/search/scholars?q=Zhang` 200 返回 3,664 位学者；`GET /api/v1/outputs/9946194881837842` 返回 `fields=["物理科学","计算机科学"]`。
- 留痕与代码：同步更新 `taxonomy.py`、`openalex_secondary.py`、`sqlite.sql`、`real_production_import.py`、`tests/etl/test_taxonomy.py`、`apps/web/src/api/format.ts`（26 个二级领域中文标签）与 `infra/deploy/docker-compose.yml`（真实统计快照目录、堆内存与发布间隔）；冒烟测试在 Windows 与 ECS 容器通过，`py_compile` 检查通过。

## 5. 评估

待人工评审。第一轮执行中修正了 3 处问题：同一成果内同 ORCID 不同姓名导致 `sch_scholar` 唯一键冲突（改用 ORCID 稳定 ID）；大规模英文标题字符多重集召回过宽导致分片超时（增加可选 `strict_title_block` 分块）；既有 `test_orcid_conflict_never_automerge` 断言与新治理口径不一致（已更新为新口径测试并新增严格分块测试）。第二轮定位并修复了统计服务首次请求因默认堆 256MB 解析约 50MB 快照触发 `OutOfMemoryError` 的线上故障；同时确认二级分类增量回填幂等（线上新增 97,907、已存在 5），以及学者投影重建完成前检索会返回“学者认领状态投影不完整”503 的时序依赖。新增 `tests/etl/test_taxonomy.py` 尚未在本地完整 pytest 套件运行（本机未安装 pytest，已用 Windows/ECS 临时冒烟脚本验证逻辑），后续需在具备 pytest 的环境补跑。

## 6. 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-12-27 | 吴昌骏 | v1.0 记录首轮万级真实数据采集、入库与 ECS 上线 |
| 2026-12-27 | 吴昌骏 | v1.1 追加第二轮十万级扩容、OpenAlex 26 个二级领域分类回填、ES/学者投影/统计重建与公网复测记录 |