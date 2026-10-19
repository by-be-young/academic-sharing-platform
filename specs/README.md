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

模板见 [`_templates/SPEC-TEMPLATE.md`](./_templates/SPEC-TEMPLATE.md)。

## 规范清单（随实现补充）

| 编号 | 名称 | 所属域 | 状态 | 覆盖模块 | 关联测试 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | [数据清洗与字段归一规则](./etl/SPEC-ETL-001-数据清洗与字段归一规则.md) | etl | **已生效 v0.1** | `data-plane/etl/clean` | `tests/unit/etl/test_clean.py` |
| SPEC-ETL-002 | [去重与学者消歧算法](./etl/SPEC-ETL-002-去重与学者消歧算法.md) | etl | **已生效 v0.1** | `data-plane/etl/dedup`, `disambig` | `tests/unit/etl/test_dedup.py` |
| SPEC-ETL-003 | 增量更新与变更检测 | etl | 待编写 | `data-plane/etl` | `tests/unit/etl/test_incremental.py` |
| SPEC-COLL-001 | [数据源接入与合规准入](./collector/SPEC-COLL-001-数据源接入与合规准入.md) | collector | **已生效 v0.1** | `data-plane/collector/sources` | `tests/unit/collector/test_source_registry.py` |
| SPEC-COLL-002 | [采集任务状态机与限速重试](./collector/SPEC-COLL-002-采集任务状态机与限速重试.md) | collector | **已生效 v0.1** | `data-plane/collector/scheduler` | `tests/unit/collector/test_state_machine.py` |
| SPEC-SRCH-001 | ES 索引映射与分词策略 | search | 待编写 | `data-plane/etl/index` | 契约测试 |
| SPEC-SRCH-002 | [检索排序与分面规则](./search/SPEC-SRCH-002-检索排序与分面规则.md) | search | **已生效 v0.1** | `services/search-service` | `tests/unit/search/test_rank.py` |
| SPEC-PORT-001 | [门户认领与审核流程](./portal/SPEC-PORT-001-门户认领与审核流程.md) | portal | **已生效 v0.1**（本次含状态机与审核流程；门户展示与成果维护待追加） | `services/scholar-service` | `tests/unit/scholar/test_claim.py` |
| SPEC-STAT-001 | 统计指标口径与共现网络 | stats | 待编写 | `data-plane/analytics` | `tests/unit/stats/test_metrics.py` |
| SPEC-SEC-001 | 认证鉴权与权限模型 | security | 待编写 | `services/auth-service`, `services/gateway` | 集成测试 |

## 规范—代码—测试对应关系表

SPEC-ETL-001/002、SPEC-SRCH-002 已 **v0.1 生效**（组长终审；SRCH-002 另含配置入口与三道防线）；SPEC-COLL-001/002、SPEC-PORT-001 经第一次评审后已 **v0.1 生效**；其余对应关系均为规划。未实现条目不能作已完成证据；代码与测试均未实现，覆盖率待实际报告回填。

> 每次提交前更新本表；PR 描述必须引用对应 SPEC 编号。

| SPEC 编号 | 规范版本 | 代码路径 | 测试路径 | 覆盖率 | 最后校验 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | v0.1（已生效） | `data-plane/etl/clean/**`（规划，未实现） | `tests/unit/etl/test_clean.py`（规划，未实现） | 待测（未实现） | 2026-10-13 终审通过（仅文档门禁） |
| SPEC-ETL-002 | v0.1（已生效） | `data-plane/etl/dedup/**`、`data-plane/etl/disambig/**`（规划，未实现） | `tests/unit/etl/test_dedup.py`（规划，未实现） | 待测（未实现） | 2026-10-13 终审通过（仅文档门禁） |
| SPEC-SRCH-002 | v0.1（已生效） | `services/search-service/**`（规划，未实现） | `tests/unit/search/test_rank.py`（规划，未实现） | 待测（未实现） | 2026-10-13 终审通过（仅文档门禁） |
| SPEC-COLL-001 | v0.1（已生效） | `data-plane/collector/sources/**`（规划，未实现） | `tests/unit/collector/test_source_registry.py`（规划，未实现） | 待测（未实现） | 2026-10-13 第一次评审通过（仅文档门禁） |
| SPEC-COLL-002 | v0.1（已生效） | `data-plane/collector/scheduler/**`（规划，未实现） | `tests/unit/collector/test_state_machine.py`（规划，未实现） | 待测（未实现） | 2026-10-13 第一次评审通过（仅文档门禁） |
| SPEC-PORT-001 | v0.1（已生效） | `services/scholar-service/**`（规划，未实现） | `tests/unit/scholar/test_claim.py`（规划，未实现） | 待测（未实现） | 2026-10-13 第一次评审通过（仅文档门禁） |
| SPEC-STAT-001 | 待编写 | `data-plane/analytics/**`（规划） | `tests/unit/stats/test_metrics.py`（规划） | 待测 | 未校验 |

## 评审规则

1. 规范必须明确三件事：**做什么（功能）/ 怎么做（接口、算法、约束）/ 做到什么程度（验收标准与度量）**；
2. 规范评审通过后方可进入编码；评审记录（评审人、意见、结论）附在 SPEC 文件末尾"评审记录"节；
3. 代码行为与规范不一致时 **以规范为准**；确需变更须先升级规范版本（修订历史留痕）。
