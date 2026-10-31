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
| SPEC-ETL-001 | [数据清洗与字段归一规则](./etl/SPEC-ETL-001-数据清洗与字段归一规则.md) | etl | **已生效 v0.2**（v0.1 已评审；v0.2 新增 R11 可能需要字段保留与空值语义待评审） | `data-plane/etl/clean` | `tests/unit/etl/test_clean.py` |
| SPEC-ETL-002 | [去重与学者消歧算法](./etl/SPEC-ETL-002-去重与学者消歧算法.md) | etl | **已生效 v0.2**（v0.1 已评审；v0.2 新增 §2.2 F 未认领学者档案待评审） | `data-plane/etl/dedup`, `disambig` | `tests/unit/etl/test_dedup.py` |
| SPEC-ETL-003 | 增量更新与变更检测 | etl | **待编写**（`TODO:待指派`） | `data-plane/etl` | `tests/unit/etl/test_incremental.py` |
| SPEC-COLL-001 | [数据源接入与合规准入](./collector/SPEC-COLL-001-数据源接入与合规准入.md) | collector | v0.2（v0.1 已生效；本轮 §2.6 需求同步待独立评审） | `data-plane/collector/sources` | `tests/unit/collector/test_source_registry.py` |
| SPEC-COLL-002 | [采集任务状态机与限速重试](./collector/SPEC-COLL-002-采集任务状态机与限速重试.md) | collector | v0.2（v0.1 已生效；本轮 §2.6 需求同步待独立评审） | `data-plane/collector/scheduler` | `tests/unit/collector/test_state_machine.py` |
| SPEC-SRCH-001 | [ES 索引映射与分词策略](./search/SPEC-SRCH-001-ES索引映射与分词策略.md) | search | 草稿 v0.3 待评审（未生效；已同步 SRS v2.2 的回滚、主标签与时间线需求） | `data-plane/etl/index` | 契约测试（Mapping/模板） |
| SPEC-SRCH-002 | [检索排序与分面规则](./search/SPEC-SRCH-002-检索排序与分面规则.md) | search | v0.3（v0.1 已生效；v0.2 条款与本轮 §2.6 需求同步待独立评审） | `services/search-service` | `tests/unit/search/test_rank.py` |
| SPEC-PORT-001 | [门户认领与审核流程](./portal/SPEC-PORT-001-门户认领与审核流程.md) | portal | v0.4（v0.1 已生效；v0.2/v0.3 条款与本轮 §2.6 需求同步待独立评审；门户展示/维护细节仍待追加） | `services/scholar-service` | `tests/unit/scholar/test_claim.py` |
| SPEC-STAT-001 | [统计指标口径与共现网络](./stats/SPEC-STAT-001-统计指标口径与共现网络.md) | stats | 草稿 v0.5 待评审（未生效；已同步 SRS v2.2 的质量、网络/热点与访问边界需求） | `data-plane/analytics` | `tests/unit/stats/test_metrics.py` |
| SPEC-SEC-001 | 认证鉴权与权限模型 | security | **待编写**（`TODO:待指派`） | `services/auth-service`, `services/gateway` | 集成测试 |
| SPEC-INN-001 | [创新项能力与验收规则](./innovation/SPEC-INN-001-创新项能力与验收规则.md) | innovation | 草稿 v0.2 待评审（未生效；九项方法与验收需求已在 SRS v2.2 确认） | `services/**`、`data-plane/analytics`（规划） | `tests/unit/innovation/**`（规划） |

## 待编写规范清单（2026-10-21 核对）

下列条目仍为**待编写**，目录或文件尚未建立；责任岗位待组长指派，Agent 不代填姓名。
需求分析阶段只能引用 6 项已生效 SPEC；待编写项不得写入类图、时序图的“已确认规则”栏。

| 编号 | 名称 | 所属域 | 当前可引用性 | 阻塞来源 | 关闭条件 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-003 | 增量更新与变更检测 | etl | 不可引用 | SRS-ETL-006；TBD-08 | 变更检测规则与补偿时点经人工确认，形成 SPEC 并评审生效 |
| SPEC-SRCH-001 | ES 索引映射与分词策略 | search | 不可引用（草稿 v0.3 待评审） | SRS-SRCH-001～004；TBD-09（已关闭，口径已落草稿 §2.2 C） | 主标签优先级与回滚窗口已由 SRS v2.2 确认；分词器/词典细化与规范独立评审仍待完成 |
| SPEC-STAT-001 | 统计指标口径与共现网络 | stats | 不可引用（草稿 v0.5 待评审） | SRS-STAT-001～005；TBD-06（计数类已关闭，SRS v2.2 §7.3.4 已确认需求，SPEC 细化待评审） | 计数、质量、网络与热点需求已由 SRS v2.2 确认，规范细化经独立评审后生效；机构计数、同分与时间窗口径已在草稿 §2.2 R4 固化 |
| SPEC-SEC-001 | 认证鉴权与权限模型 | security | 不可引用 | SRS-SEC-001/002；TBD-03 | 角色、对象级权限与审计边界人工确认后评审生效 |
| SPEC-INN-001 | 创新项能力与验收规则 | innovation | 不可引用（草稿 v0.2 待评审） | SRS-INN-001；SRS-OPT-001～009；TBD-12（选择已关闭，SRS v2.2 §7.3.8 已确认评价指标，SPEC 细化待评审） | 首版方法与指标已由 SRS v2.2 §7.3.8 确认，本规范独立评审后生效 |
| SPEC-PORT-001（追加范围） | 门户展示字段与成果维护流程 | portal | 可引用 v0.1 规则、v0.2 §2.2 M～O 与 v0.3 §2.2 P～R（v0.2/v0.3 待评审） | SRS-PORT-001、006；TBD-03（可见性、共同维护、撤权已关闭） | 门户展示字段与维护流程细节追加并经评审后升版 |
| 管理域规范 | 采集任务管理、数据治理工作台与审计 | admin | 不可引用 | SRS-ADM-001/002；TBD-04/11 | 编号分配与 SPEC 评审生效 |

> 上述条目只是待办登记，不是已批准规则；关闭前不得据此编码或验收。

## 规范—代码—测试对应关系表

SPEC-ETL-001/002、SPEC-SRCH-002 已 **v0.1 生效**（组长终审；SRCH-002 另含配置入口与三道防线）；SPEC-COLL-001/002 经第一次评审后已 **v0.1 生效**；SPEC-PORT-001 **v0.1 已生效**，v0.2 的可见性/共同维护/撤权与 v0.3 的账号唯一性/未认领档案/回填规则待评审；SPEC-STAT-001 为 **v0.5 草稿**，计数类口径已回填、整体仍未生效；SPEC-SRCH-001 与 SPEC-INN-001 于 2026-10-24 建立 **草稿**（未生效，SRCH-001 已于 2026-10-29 升至 v0.2）；其余对应关系均为规划。**2026-10-29 同步**：按用户确认的四项口径（账号—学者 1:0..1、署名角色可空、未认领学者档案与认领回填、可能需要字段保留）更新 ETL-001/002、PORT-001、SRCH-001/002、STAT-001，新增条款均标待评审。未实现条目不能作已完成证据；代码与测试均未实现，覆盖率待实际报告回填。

> 每次提交前更新本表；PR 描述必须引用对应 SPEC 编号。

| SPEC 编号 | 规范版本 | 代码路径 | 测试路径 | 覆盖率 | 最后校验 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | v0.2（v0.1 已生效；v0.2 待评审） | `data-plane/etl/clean/**`（规划，未实现） | `tests/unit/etl/test_clean.py`（规划，未实现） | 待测（未实现） | 2026-10-13 终审通过；2026-10-29 追加 R11（待评审） |
| SPEC-ETL-002 | v0.2（v0.1 已生效；v0.2 待评审） | `data-plane/etl/dedup/**`、`data-plane/etl/disambig/**`（规划，未实现） | `tests/unit/etl/test_dedup.py`（规划，未实现） | 待测（未实现） | 2026-10-13 终审通过；2026-10-29 追加 §2.2 F（待评审） |
| SPEC-ETL-003 | 待编写（`TODO:待指派`） | `data-plane/etl/**`（规划，未实现） | `tests/unit/etl/test_incremental.py`（规划，未实现） | 待测 | 未校验 |
| SPEC-SRCH-001 | 草稿 v0.3 待评审（未生效；已同步 SRS v2.2 的回滚、主标签与时间线需求） | `data-plane/etl/index/**`（规划，未实现） | 契约测试（规划） | 待测 | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |
| SPEC-SRCH-002 | v0.3（v0.1 已生效；v0.2 条款与本轮 §2.6 需求同步待独立评审） | `services/search-service/**`（规划，未实现） | `tests/unit/search/test_rank.py`（规划，未实现） | 待测（未实现） | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |
| SPEC-COLL-001 | v0.2（v0.1 已生效；本轮 §2.6 需求同步待独立评审） | `data-plane/collector/sources/**`（规划，未实现） | `tests/unit/collector/test_source_registry.py`（规划，未实现） | 待测（未实现） | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |
| SPEC-COLL-002 | v0.2（v0.1 已生效；本轮 §2.6 需求同步待独立评审） | `data-plane/collector/scheduler/**`（规划，未实现） | `tests/unit/collector/test_state_machine.py`（规划，未实现） | 待测（未实现） | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |
| SPEC-PORT-001 | v0.4（v0.1 已生效；v0.2/v0.3 条款与本轮 §2.6 需求同步待独立评审；门户展示/维护细节仍待追加） | `services/scholar-service/**`（规划，未实现） | `tests/unit/scholar/test_claim.py`（规划，未实现） | 待测（未实现） | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |
| SPEC-STAT-001 | 草稿 v0.5 待评审（未生效；已同步 SRS v2.2 的质量、网络/热点与访问边界需求） | `data-plane/analytics/**`（规划） | `tests/unit/stats/test_metrics.py`（规划） | 待测 | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |
| SPEC-SEC-001 | 待编写（`TODO:待指派`） | `services/auth-service/**`、`services/gateway/**`（规划，未实现） | 集成测试（规划） | 待测 | 未校验 |
| SPEC-INN-001 | 草稿 v0.2 待评审（未生效；九项方法与验收需求已在 SRS v2.2 确认） | `services/**`、`data-plane/analytics/**`（规划，未实现） | `tests/unit/innovation/**`（规划） | 待测 | 2026-10-31 同步 SRS v2.2 已确认需求；新增版本待独立评审 |

## 评审规则

1. 规范必须明确三件事：**做什么（功能）/ 怎么做（接口、算法、约束）/ 做到什么程度（验收标准与度量）**；
2. 规范评审通过后方可进入编码；评审记录（评审人、意见、结论）附在 SPEC 文件末尾"评审记录"节；
3. 代码行为与规范不一致时 **以规范为准**；确需变更须先升级规范版本（修订历史留痕）。

## 2026-10-31 SRS 需求关闭同步

SRS v2.2 的 TBD-01～13 需求决策全部关闭；残留九项采用 A 的决定由本会话用户明确给出，姓名按指令暂不填写。STAT-001 v0.5、INN-001 v0.2、SRCH-001 v0.3 为同步后的草稿；PORT-001 v0.4、SRCH-002 v0.3、COLL-001/002 v0.2 仅追加 SRS 已确认需求引用，新增版本待独立评审，旧生效范围保留。ETL-003/SEC-001 与业务契约仍待编写；这些设计/执行任务不再冒充 SRS 业务口径未决定，也不因 SRS 关闭而宣称已实现或已验收。
