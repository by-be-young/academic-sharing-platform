# ES 索引映射与分词策略（数据库设计交付件）

> **上游依据**：[SPEC-SRCH-001](../../../../specs/search/SPEC-SRCH-001-ES索引映射与分词策略.md) §2.2 A～H；[SPEC-SRCH-002](../../../../specs/search/SPEC-SRCH-002-检索排序与分面规则.md)；[架构设计](../../../01-项目框架与架构设计.md) §6.3；SRS v2.5 DAT-003/004、SRCH-001/006；ADR-001（存储分离）。
> **下游文档**：[数据库设计说明书](../数据库设计说明书.md) §7、检索服务实现、`data-plane/etl/index`、重建与切换脚本。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-15 | 吴文轩 / 待检索负责人复核 | 首版：三个索引的字段映射、分词、分面、别名与重建校验；映射文件见 `mappings/` |
| v0.2 | 2026-11-26 | 刘正阳 / 吴昌骏 | 按 T-02 补 `merged_into`、`is_deleted`、`content_hash` 三个成果投影字段；`title_norm` 不投影；`is_deleted` 与源列 `deleted` 命名不同 |
| v0.3 | 2026-11-27 | 王立斌 / 吴昌骏 | 按 D27 结论固定 `is_deleted` 为唯一投影名，源列 `deleted` 只在写入时映射一次，模板、映射文档与重建脚本统一读投影名 |
| v0.4 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 统一 Pinyin 口径：模板已启用 `pinyin` 分析器，部署必须安装 `analysis-pinyin`；同义词种子改为已建立；同步 v0.7 SPEC |
| v0.5 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 同义词改为仅查询期生效：索引分析器只用 IK，`synonym_graph` 仅用于搜索分析器，避免索引期不支持导致建索引失败 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-15 | 吴文轩 | 建立 ES 映射说明与三份 index template；依据 SPEC-SRCH-001 固化字段分组与规则；待检索负责人复核 |
| 2026-11-17 | 吕海齐 | 授权阶段设计归档审核；已确认共同规则优先，剩余实施/验证项由吕海齐跟进，详见阶段审核任务卡 TASK-component-b-review-001 |
| 2026-11-26 | 刘正阳 | 按 T-02 补 `merged_into`、`is_deleted`、`content_hash` 三个投影字段并更新模板；`is_deleted` 与源列 `deleted` 命名不同 |
| 2026-11-27 | 王立斌 | 按 D27 结论统一投影字段名与查询排除规则；版本升至 v0.3 |
| 2026-11-30 | 吴昌骏 | 统一 Pinyin 口径为启用；模板与本地 ES 镜像均安装 `analysis-pinyin`；同义词种子已建立；版本升至 v0.4 |
| 2026-11-30 | 吴昌骏 | 同义词改为仅查询期生效，三份模板索引分析器去除 `synonym_graph`；版本升至 v0.5 |

## 1. 范围

本文定义 ES 侧**索引结构、字段类型、分词与分面配置**，交付三份可直接 `PUT` 的 index template：

| 索引（别名） | 物理命名 | 模板文件 | 用途 |
| --- | --- | --- | --- |
| `asp_outputs` | `asp_outputs_v<N>` | `mappings/asp_outputs.template.json` | 成果检索、分面、排序 |
| `asp_scholars` | `asp_scholars_v<N>` | `mappings/asp_scholars.template.json` | 学者检索 |
| `asp_institutions` | `asp_institutions_v<N>` | `mappings/asp_institutions.template.json` | 机构检索 |

不在本文范围：检索接口参数与错误码（`contracts/openapi/search.openapi.yaml`）、排序打分公式（SPEC-SRCH-002）、字段级契约（`contracts/schemas/`）。

## 2. 硬规则（来自 SPEC-SRCH-001 §2.2 A）

1. **只写物理索引** `asp_outputs_v<N>`，**读只走别名** `asp_outputs`；别名同一时刻只指向一个物理索引。
2. Mapping **不兼容变更**（字段类型、分词器、层级语义变化）→ 新建 `N+1` 并**全量重建**，不原地改 mapping。
3. 切换顺序固定：建新索引与模板 → 全量回填 → 校验（§5）→ **原子切换别名** → 记录切换结果；旧索引保留 **7 天**回滚窗口。
4. 分词器或词典变更视为不兼容变更，按第 2 条处理。

## 3. 字段映射（asp_outputs）

按 SPEC-SRCH-001 §2.2 B 的八个分组落地：

| 分组 | 字段 | 类型 | 说明 |
| --- | --- | --- | --- |
| 标识与判别 | `output_id` | keyword | 统一成果标识 |
| | `output_type` | keyword | paper/patent/project/award，分面字段 |
| | `source_id` | keyword | 首发来源标识 |
| 文本 | `title` | text（ik_max_word，查询 ik_smart） | 权重最高（boost 由查询侧给） |
| | `abstract` | text（ik_max_word） | 可选，无摘要时缺字段 |
| | `keywords` | keyword 数组 | 关键词原样；另设 `keywords_text`（text）供匹配 |
| | `venue` | text（ik_max_word） + `venue_raw` keyword | 期刊/会议 |
| 时间 | `publish_date` | date（`yyyy-MM-dd\|\|yyyy-MM\|\|yyyy`） | 按精度写入，不补造月日 |
| | `publish_year` | integer | 便捷过滤与分面 |
| | `date_precision` | keyword | day/month/year/unknown |
| 关系 | `authors` | nested：`scholar_id`(keyword)、`name`(text ik)、`order`(integer)、`affiliation_raw`(text)、`institution_id`(keyword) | 署名顺序与单位保留 |
| | `institution_ids` | keyword 数组 | 机构过滤/聚合用（扁平副本） |
| | `author_names_text` | text（ik_max_word） | 姓名字段整体匹配用 |
| 认领状态 | `claim_status` | keyword（`claimed` / `unclaimed`） | **仅展示标注**，不作默认过滤、不参与默认排序 |
| 领域 | `field_codes` | keyword 数组 | 全部领域代码 |
| | `primary_field_code` | keyword | 主领域，唯一 |
| | `field_version` | keyword | 分类体系版本 |
| | `is_unclassified` | boolean | 无有效映射为 true（写 `UNCLASSIFIED`） |
| 来源与追溯 | `source_ids` | keyword 数组 | 归并后多来源 |
| | `source_urls` | keyword 数组（`index: false`） | 仅存储，供展示 |
| | `collected_at` | date | 采集时间 |
| | `license` | keyword | 许可标识 |
| | `is_mock` | boolean | 模拟数据标识，不得与正式混同 |
| 派生指标 | `citation_count` | integer（`null_value: -1`） | 仅排序与展示，不作真实性证明 |
| | `updated_at` | date | ETL 增量与重建校验用 |

T-02 基线在 `out_output` 增加的四个列中，三个参与投影、一个不投影：

| 列 | 投影字段 | 类型 | 用途 |
| --- | --- | --- | --- |
| `merged_into` | `merged_into` | keyword | 归并后仍保留旧文档时用于标记；查询默认过滤非空值 |
| `deleted` | `is_deleted` | boolean | 逻辑删除；查询默认 `must_not is_deleted = true` |
| `content_hash` | `content_hash` | keyword（`index: false`） | 重建校验按指纹比对，不参与检索 |
| `title_norm` | 不投影 | — | 仅用于库内去重候选比对 |

嵌套说明：`authors` **定稿为 `nested`**——机构排名与“同一位作者同时满足姓名+机构”的查询都依赖它；若后续压测发现内存压力，再按不兼容变更流程降级为 `object`（需重建索引）。

## 4. 另外两个索引

### 4.1 `asp_scholars`

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `scholar_id` | keyword | |
| `name` | text（ik_max_word）+ `name.raw` keyword | 姓名匹配 |
| `name_pinyin` | text（pinyin analyzer） | 拼音检索；模板已启用，部署环境必须安装 `analysis-pinyin`，缺失时索引创建失败 |
| `institution_id` / `institution_name` | keyword / text | 机构过滤与展示 |
| `field_codes` | keyword 数组 | 领域 |
| `output_count` | integer | 派生指标 |
| `citation_sum` | integer | 派生指标 |
| `claim_status` | keyword | 未认领标注 |
| `updated_at` | date | |

### 4.2 `asp_institutions`

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `institution_id` | keyword | |
| `name` | text（ik_max_word）+ `name_norm` keyword | 规范名与归一名 |
| `name_en` | text（english） | 英文名 |
| `aliases` | keyword 数组 | 别名 |
| `country` | keyword | 分面 |
| `output_count` | integer | 派生指标 |

## 5. 分面与排序

| 分面 | 字段 | 配置要点 |
| --- | --- | --- |
| 成果类型 | `output_type` | keyword + doc_values |
| 领域 | `field_codes` | keyword，多值聚合；另支持 `primary_field_code` |
| 年份 | `publish_year` | histogram（interval=1） |
| 机构 | `institution_ids` | keyword，terms 聚合 |
| 来源 | `source_ids` | keyword |

- 聚合用 `filter + terms` 组合；热点分面结果缓存 Redis（`asp:search:facet:{queryHash}`，TTL 5 min）。
- 排序：`_score` × `citation_count` 对数归一 × `recency` 衰减，用 `function_score`（公式见 SPEC-SRCH-002，本文不复制）。
- **不参与默认排序/过滤**：`claim_status`、`is_mock`（后者仅用于“排除模拟数据”的显式开关）。

## 6. 分词与词典

| 文本 | 建索引 | 查询 | 说明 |
| --- | --- | --- | --- |
| 标题、摘要、关键词文本 | `ik_max_word` | `ik_smart` | 架构 §6.3 建议值 |
| 人名、机构名 | `ik_max_word` | `ik_smart` | 启用自定义词典与同义词 |
| 领域代码、类型、标识 | 不分词（keyword） | term 查询 | — |

同义词过滤器 `cn_synonym` 使用 `synonym_graph`，只挂在查询分析器 `asp_ik_search`；索引分析器 `asp_ik_index` 只用 IK，不挂同义词。`synonym_graph` 在 Elasticsearch 中仅支持查询期，挂到索引期会导致索引创建失败。词典：种子文件 `data/seeds/synonyms.txt`（已建立，见 `data/seeds/README.md`），由数据治理维护，不硬编码；变更走重建流程。

## 7. 重建与切换校验（SPEC-SRCH-001 §2.2 G）

切换别名前必须核对，全部通过才切：

| # | 校验项 | 判据 |
| --- | --- | --- |
| 1 | 文档总数 | 与事实源 `out_output` 有效记录数一致 |
| 2 | 分组计数 | 按 `output_type`、`source_ids`、`field_codes` 抽样与库一致 |
| 3 | 未分类数 | `is_unclassified=true` 文档数 = 库中无映射记录数 |
| 4 | 抽样可回溯 | 随机 20 条：标题、时间、署名、来源均可回到事实记录 |
| 5 | 别名唯一 | `asp_outputs` 只指向一个物理索引 |

## 8. 容量与运维

| 项 | 取值 | 说明 |
| --- | --- | --- |
| 分片 | 一期 1 主 1 副 | 100 万条文档，单分片 < 50 GB |
| 副本 | 演示环境 1；生产建议 1 | 单节点时副本需 `number_of_replicas: 0` |
| 刷新间隔 | `refresh_interval: 5s`（写入期可调 30s） | 与“事实到检索可见 ≤ 5 分钟”一致 |
| 旧索引保留 | 7 天 | 回滚窗口（SRS §7.3.5） |
| 监控 | 集群黄/红、查询 P95、段合并 | 接架构 §10 观测 |

## 9. 已定项与维护责任

| # | 事项 | 找谁 |
| --- | --- | --- |
| 1 | ~~`authors` 用 nested 还是 object~~ **已定：nested** | 检索负责人知会即可 |
| 2 | ~~pinyin 插件是否可用~~ **已定：启用**；`infra/compose/elasticsearch/Dockerfile` 安装 `analysis-pinyin`，启动时 `_cat/plugins` 校验 | 部署负责人 |
| 3 | 同义词维护负责人吕海齐；种子文件为 `data/seeds/synonyms.txt`，词典内容由数据治理维护，变更按 SPEC-SRCH-001 v0.7 A.3 处理 | 数据治理 |
| 4 | 缺失不写索引字段，不使用 -1 伪造计数；HTTP 契约可返回 null | 排序负责人 |
| 5 | 对外字段以 `contracts/schemas/` 为事实源；ES 物理映射由本目录维护 | B-1 |
| 6 | `is_deleted` 为唯一投影字段名，源列 `deleted` 仅在写索引时映射一次；查询默认排除 `is_deleted=true` 与 `merged_into` 非空文档 | 见 DDL验证记录 §五 D27 |

---

## 附录：文件与使用

| 文件 | 用途 |
| --- | --- |
| `mappings/asp_outputs.template.json` | 成果索引模板（settings + mappings + alias） |
| `mappings/asp_scholars.template.json` | 学者索引模板 |
| `mappings/asp_institutions.template.json` | 机构索引模板 |

创建示例（别名在模板 `aliases` 中声明，指向占位名，实际按版本替换）：

```bash
curl -X PUT "http://localhost:9200/_index_template/asp_outputs" \
     -H 'Content-Type: application/json' \
     --data-binary @mappings/asp_outputs.template.json

curl -X PUT "http://localhost:9200/asp_outputs_v1"   # 或由 etl/index 创建并原子切换别名
```
