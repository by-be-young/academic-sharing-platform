# specs/ — 规范驱动开发（SDD）规范库

> **规范即源码**：所有核心模块在编码前必须先有规范，规范纳入版本管理与评审。
> 对应任务书 三·（一）规范驱动开发，交付证据 = 本目录 + 下方"规范—代码—测试对应关系表"。

## 规范目录

| 域 | 目录 | 范围 |
| --- | --- | --- |
| 采集 | [`collector/`](./collector/) | 数据源接入、调度、限速、快照、任务状态机 |
| 处理 | [`etl/`](./etl/) | 清洗规则、去重、消歧、归并、增量更新、数据质量门禁 |
| 检索 | [`search/`](./search/) | 索引映射、分词、分面、排序打分、联想 |
| 门户 | [`portal/`](./portal/) | 学者门户、认领申请与审核、防冒领校验 |
| 统计 | [`stats/`](./stats/) | 排行榜口径、共现网络、热点时序、推荐 |
| 管理 | [`admin/`](./admin/) | 采集任务管理、数据治理工作台、审计 |
| 安全 | [`security/`](./security/) | 鉴权、权限模型、合规红线 |
| 创新 | [`innovation/`](./innovation/) | 已纳入创新的能力规则与独立验收场景（推荐、成果补充说明、来源完整度、时间线、完善度提示、治理影响预览等） |

模板见 [`_templates/SPEC-TEMPLATE.md`](./_templates/SPEC-TEMPLATE.md)。

## 规范清单（随实现补充）

| 编号 | 名称 | 所属域 | 状态 | 覆盖模块 | 关联测试 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | [数据清洗与字段归一规则](./etl/SPEC-ETL-001-数据清洗与字段归一规则.md) | etl | 文档评审通过 v0.4（实现与测试未验收） | `data-plane/etl/clean` | `tests/unit/etl/test_clean.py` |
| SPEC-ETL-002 | [去重与学者消歧算法](./etl/SPEC-ETL-002-去重与学者消歧算法.md) | etl | 文档评审通过 v0.4（实现与测试未验收） | `data-plane/etl/dedup`, `disambig` | `tests/unit/etl/test_dedup.py` |
| SPEC-ETL-003 | 增量更新与变更检测 | etl | **待编写**（张曹远臻） | `data-plane/etl` | `tests/unit/etl/test_incremental.py` |
| SPEC-COLL-001 | [数据源接入与合规准入](./collector/SPEC-COLL-001-数据源接入与合规准入.md) | collector | 文档评审通过 v0.3（实现与测试未验收） | `data-plane/collector/sources` | `tests/unit/collector/test_source_registry.py` |
| SPEC-COLL-002 | [采集任务状态机与限速重试](./collector/SPEC-COLL-002-采集任务状态机与限速重试.md) | collector | 文档评审通过 v0.3（实现与测试未验收） | `data-plane/collector/scheduler` | `tests/unit/collector/test_state_machine.py` |
| SPEC-SRCH-001 | [ES 索引映射与分词策略](./search/SPEC-SRCH-001-ES索引映射与分词策略.md) | search | 文档评审通过 v0.5（实现与测试未验收） | `data-plane/etl/index` | 契约测试（Mapping/模板） |
| SPEC-SRCH-002 | [检索排序与分面规则](./search/SPEC-SRCH-002-检索排序与分面规则.md) | search | 文档评审通过 v0.5（实现与测试未验收） | `services/search-service` | `tests/unit/search/test_rank.py` |
| SPEC-PORT-001 | [门户认领与审核流程](./portal/SPEC-PORT-001-门户认领与审核流程.md) | portal | 文档评审通过 v0.6（实现与测试未验收） | `services/scholar-service` | `tests/unit/scholar/test_claim.py` |
| SPEC-STAT-001 | [统计指标口径与共现网络](./stats/SPEC-STAT-001-统计指标口径与共现网络.md) | stats | 文档评审通过 v0.7（实现与测试未验收） | `data-plane/analytics` | `tests/unit/stats/test_metrics.py` |
| SPEC-SEC-001 | 认证鉴权与权限模型 | security | **待编写**（张曹远臻） | `services/auth-service`, `services/gateway` | 集成测试 |
| SPEC-INN-001 | [创新项能力与验收规则](./innovation/SPEC-INN-001-创新项能力与验收规则.md) | innovation | 文档评审通过 v0.4（实现与测试未验收） | `services/**`、`data-plane/analytics`（规划） | `tests/unit/innovation/**`（规划） |

## 规范补充范围与本轮处置（2026-11-03）

2026-11-12接口设计同步：相关五域HTTP契约与共享模型已形成[24操作设计草案](../contracts/接口设计草案目录.md)，见[接口说明书](../docs/05-构件设计/api/接口设计说明书.md)。TODO:待人工评审；现有SPEC版本及业务规则保持原记录，正文历史“契约待建立”不表示草案已批准。排序参数、重试状态迁移、任务所有权和事件生产者差异见说明书D-02/D-05/D-06；完整一期扩展、AsyncAPI及缺失SPEC仍待补齐。

九份现有SPEC的当前文档版本均已按用户授权完成评审，可以作为对应范围的文档依据。未形成的规范或追加细节不属于本次已有文档评审对象，不因此认定已完成。

| 范围 | 当前状态 | 本轮处置 |
| --- | --- | --- |
| SPEC-ETL-003、SPEC-SEC-001、管理域规范 | 尚未形成完整文件 | 不作为已有规范引用；不在本轮新增开发安排 |
| SPEC-SRCH-001、SPEC-STAT-001、SPEC-INN-001 | 当前文档评审通过，版本见上表 | 关闭原草稿待评审项；实现与测试未验收 |
| SPEC-PORT-001 追加范围 | 当前已有状态机、审核、可见性、共同维护及撤权条款评审通过；展示字段和维护流程的进一步细节未追加 | 只认可现有文档范围，不把未写内容算作已交付 |

## 规范—代码—测试对应关系表

九份现有规范已完成2026-11-03本轮文档评审。以下代码和测试路径表示原规范的对应范围；未实现条目、覆盖率和配置落地不作为完成证据。

> 每次提交前更新本表；PR 描述必须引用对应 SPEC 编号。

| SPEC 编号 | 规范版本 | 代码路径 | 测试路径 | 覆盖率 | 最后校验 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | 文档评审通过 v0.4（实现与测试未验收） | `data-plane/etl/clean/**`（规划，未实现） | `tests/unit/etl/test_clean.py`（规划，未实现） | 待测（未实现） | 2026-11-03 用户授权文档评审通过 |
| SPEC-ETL-002 | 文档评审通过 v0.4（实现与测试未验收） | `data-plane/etl/dedup/**`、`data-plane/etl/disambig/**`（规划，未实现） | `tests/unit/etl/test_dedup.py`（规划，未实现） | 待测（未实现） | 2026-11-03 用户授权文档评审通过 |
| SPEC-ETL-003 | 待编写（张曹远臻） | `data-plane/etl/**`（规划，未实现） | `tests/unit/etl/test_incremental.py`（规划，未实现） | 待测 | 未校验 |
| SPEC-SRCH-001 | 文档评审通过 v0.5（实现与测试未验收） | `data-plane/etl/index/**`（规划，未实现） | 契约测试（规划） | 待测 | 2026-11-03 用户授权文档评审通过 |
| SPEC-SRCH-002 | 文档评审通过 v0.5（实现与测试未验收） | `services/search-service/**`（规划，未实现） | `tests/unit/search/test_rank.py`（规划，未实现） | 待测（未实现） | 2026-11-03 用户授权文档评审通过 |
| SPEC-COLL-001 | 文档评审通过 v0.3（实现与测试未验收） | `data-plane/collector/sources/**`（规划，未实现） | `tests/unit/collector/test_source_registry.py`（规划，未实现） | 待测（未实现） | 2026-11-03 用户授权文档评审通过 |
| SPEC-COLL-002 | 文档评审通过 v0.3（实现与测试未验收） | `data-plane/collector/scheduler/**`（规划，未实现） | `tests/unit/collector/test_state_machine.py`（规划，未实现） | 待测（未实现） | 2026-11-03 用户授权文档评审通过 |
| SPEC-PORT-001 | 文档评审通过 v0.6（实现与测试未验收） | `services/scholar-service/**`（规划，未实现） | `tests/unit/scholar/test_claim.py`（规划，未实现） | 待测（未实现） | 2026-11-03 用户授权文档评审通过 |
| SPEC-STAT-001 | 文档评审通过 v0.7（实现与测试未验收） | `data-plane/analytics/**`（规划） | `tests/unit/stats/test_metrics.py`（规划） | 待测 | 2026-11-03 用户授权文档评审通过 |
| SPEC-SEC-001 | 待编写（张曹远臻） | `services/auth-service/**`、`services/gateway/**`（规划，未实现） | 集成测试（规划） | 待测 | 未校验 |
| SPEC-INN-001 | 文档评审通过 v0.4（实现与测试未验收） | `services/**`、`data-plane/analytics/**`（规划，未实现） | `tests/unit/innovation/**`（规划） | 待测 | 2026-11-03 用户授权文档评审通过 |

## 评审规则

1. 规范必须明确三件事：**做什么（功能）/ 怎么做（接口、算法、约束）/ 做到什么程度（验收标准与度量）**；
2. 规范评审通过后方可进入编码；评审记录（评审人、意见、结论）附在 SPEC 文件末尾"评审记录"节；
3. 代码行为与规范不一致时 **以规范为准**；确需变更须先升级规范版本（修订历史留痕）。

## 2026-10-31 SRS 需求关闭同步

SRS v2.2 的 TBD-01～13 需求决策全部关闭；残留九项采用 A 的决定由本会话用户明确给出。STAT-001 v0.5、INN-001 v0.2、SRCH-001 v0.3 为同步后的草稿；PORT-001 v0.4、SRCH-002 v0.3、COLL-001/002 v0.2 仅追加 SRS 已确认需求引用，新增版本待独立评审，旧生效范围保留。ETL-003/SEC-001 与业务契约仍待编写；这些设计/执行任务不再冒充 SRS 业务口径未决定，也不因 SRS 关闭而宣称已实现或已验收。

## 2026-11-03 当前评审口径

吴昌骏、张曹远臻、雷俊杰、林绍宁（2026-11-03用户授权登记）；负责人林绍宁、审核人吴昌骏。ETL-001/002、COLL-001/002、PORT-001、SRCH-001/002、STAT-001、INN-001均已按用户授权完成本轮文档评审；旧草稿或未评审描述属于历史版本。未实现的代码、契约和测试不列为本次文档待办，也不记为已完成。本轮修正时间衰减单位及统计跨服务数据访问表述。

九份现有SPEC的当前文档版本均完成本轮用户授权评审。状态以各文件末尾2026-11-03结论为准；不把未编写的SPEC、契约或代码算作已经交付。

## 修订记录

| 日期 | 修改人 / 审核人 | 说明 |
| --- | --- | --- |
| 2026-11-03 | 林绍宁 / 吴昌骏 | 同步九份现有SPEC的文档评审状态和当前版本，关闭旧草稿待评审项；保留未形成文件及实现验收边界 |
