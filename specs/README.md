# specs/ — 规范驱动开发（SDD）规范库

> **规范即源码**：所有核心模块在编码前必须先有规范，规范纳入版本管理与评审。
> 对应任务书 三·（一）规范驱动开发，交付证据 = 本目录 + 下方"规范—代码—测试对应关系表"。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-30 | 刘凯文 / 吴昌骏 | T-07 收口：补版本变更历史与修订记录；规范清单保持 12 份并指向 SPEC-ADM-001 |
| v1.1 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 评审通过：12 份 SPEC 统一审核人署名；确认规范可用于代码阶段 |
| v1.2 | 2026-11-30 | 吴昌骏 / 吴昌骏 | SPEC-SRCH-001 升 v0.7：同义词种子由规划改为已建立；同步规范索引版本 |
| v1.3 | 2026-11-30 | 吴昌骏 / 吴昌骏 | SPEC-SRCH-001 升 v0.8：同义词仅查询期生效；补 Pinyin 与本地 ES 实跑验证 |
| v1.4 | 2026-12-16 | 雷俊杰 / 吴昌骏 | 登记 C2-05 门户维护实现、实际测试路径与本轮覆盖率 |
| v1.5 | 2026-12-17 | 雷俊杰 | 登记 C2-02 固定快照、图算法、预测与本地验证 |
| v1.6 | 2026-12-17 | 雷俊杰 | 登记 C2-03 万级合成采集、增量与质量复算实现/测试入口 |
| v1.7 | 2026-12-18 | 雷俊杰 | 按补充说明中指令登记 C2-03 当前任务负责人雷俊杰 |
| v1.8 | 2026-12-27 | 吴昌骏 / 吴昌骏 | SPEC-SEC-001 升 v1.1：开放匿名自助注册，认证扩为五个操作（含 `register`）；登记实现与本地测试入口 |
| v1.9 | 2026-12-29 | 吴昌骏 / 吴昌骏 | 核对并同步 12 份 SPEC 的实现版本与真实代码/测试路径；SPEC-SRCH-001 升 v0.9 对齐索引字段与响应期派生口径，清除规划态与失效路径 |
| v1.10 | 2026-12-29 | 吴昌骏 | 同步 SPEC-STAT-001 v0.14 与两年递推回归入口 |
| v2.0 | 2026-12-29 | 吴昌骏 / 吴昌骏 | 按代码实现统一规范实现状态、验证口径与署名 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-03 | 林绍宁 | 同步九份现有 SPEC 的文档评审状态和当前版本，关闭旧工作稿已评审项 |
| 2026-11-14 | 雷俊杰 | 登记 D-01～D-06 采用、D-07 本期不纳入及四份 SPEC 新版本 |
| 2026-11-15 | 吴昌骏 | 登记 SPEC-ETL-003 草案 v0.1，明确负责人与起草人 |
| 2026-11-15 | 吴昌骏 | 登记 SPEC-ETL-003 通读确认状态与评审进展 |
| 2026-11-15 | 吴昌骏 | 登记 SPEC-ETL-003 文档评审通过（雷俊杰，无修改意见） |
| 2026-11-27 | 王立斌 | 清单扩为 12 份并统一状态表述；新增 SPEC-SEC-001、SPEC-ADM-001 |
| 2026-11-29 | 邹恒洲 | 同步四份前置规范修订版本，不将历史评审作为新增修订的审核结论 |
| 2026-11-30 | 刘凯文 | 按 T-07 动作 6 补两张模板表，规范数量口径不变 |
| 2026-11-30 | 吴昌骏 | 完成 12 份 SPEC 审核；统一审核人署名，确认规范可进入代码阶段 |
| 2026-11-30 | 吴昌骏 | SPEC-SRCH-001 同义词种子改为已建立并升 v0.7；同步索引 |
| 2026-11-30 | 吴昌骏 | SPEC-SRCH-001 同义词改为仅查询期生效并升 v0.8；同步索引 |
| 2026-12-16 | 雷俊杰 | 更新 SPEC-PORT-001 的 C2-05 实现与测试索引 |
| 2026-12-18 | 雷俊杰 | C2-03 本次任务负责人更正为雷俊杰，原默认署名条目保留为历史 |
| 2026-12-27 | 吴昌骏 | 按 AUTH-REG-01 将 SPEC-SEC-001 升 v1.1：开放匿名自助注册，认证操作扩为注册、登录、刷新、退出、当前身份五个；同步规范清单与对应关系表 |
| 2026-12-29 | 吴昌骏 | 依据代码/测试实际落点更新规范清单与对应关系表：同步 ETL-001/002/003、COLL-001/002、SRCH-001、PORT-001、ADM-001、INN-001、STAT-001 版本与路径，修正失效测试路径与表格断行 |
| 2026-12-29 | 吴昌骏 | 同步 SPEC-STAT-001 v0.14 与两年递推回归入口 |

## 规范目录

| 域 | 目录 | 范围 |
| --- | --- | --- |
| 采集 | [`collector/`](./collector/) | 数据源接入、调度、限速、快照、任务状态机 |
| 处理 | [`etl/`](./etl/) | 清洗规则、去重、消歧、归并、增量更新、数据质量门禁 |
| 检索 | [`search/`](./search/) | 索引映射、分词、分面、排序打分、联想 |
| 门户 | [`portal/`](./portal/) | 学者门户、认领申请与审核、成果维护、防冒领校验 |
| 统计 | [`stats/`](./stats/) | 排行榜口径、共现网络、热点时序、预测、相关成果与时间线 |
| 管理 | [`admin/`](./admin/) | 数据治理队列、影响预览与执行、审计、权限配置 |
| 安全 | [`security/`](./security/) | 认证、会话、权限码与对象级授权 |
| 创新 | [`innovation/`](./innovation/) | 已纳入创新的能力规则与独立验收场景 |

模板见 [`_templates/SPEC-TEMPLATE.md`](./_templates/SPEC-TEMPLATE.md)。

## 规范清单

12 份规范全部成文。状态栏登记文档评审结论（「文档评审通过 vX」或「设计修订 vX」）与审核人，并同步最近一次实现登记；实现状态、代码/测试路径与最近校验以「规范—代码—测试对应关系表」为准，各模块实现与验证状态在对应表登记。正文中保留的 `SRS v2.2` 引用是评审时点记录；当前需求基线为 SRS v2.5。

| 编号 | 名称 | 所属域 | 状态 | 覆盖模块 | 关联测试 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | [数据清洗与字段归一规则](./etl/SPEC-ETL-001-数据清洗与字段归一规则.md) | etl | 文档评审通过 v0.9；专利日期回退顺序由王立斌于 2026-12-04 确认；R12 未来年份异常由用户 2026-12-29 确认；v0.9 登记清洗、下架维护与来源完整度读模型实现；数据库字段 GAP 待决 | `data-plane/etl/clean`、`data-plane/etl/merge/repair.py`、`services/output-service`（来源完整度） | `tests/unit/etl/test_clean.py`、`tests/unit/etl/test_repair.py`、`services/output-service/src/test/java/com/asp/output/application/ReadOutputsTest.java` |
| SPEC-ETL-002 | [去重与学者消歧算法](./etl/SPEC-ETL-002-去重与学者消歧算法.md) | etl | 文档评审通过 v0.6；整稿完成；审核人 吴昌骏（2026-11-30）；dedup/disambig 已实现并有单元测试 | `data-plane/etl/dedup`, `disambig` | `tests/unit/etl/test_dedup.py`、`tests/unit/etl/test_disambig.py` |
| SPEC-ETL-003 | [增量更新与变更检测](./etl/SPEC-ETL-003-增量更新与变更检测.md) | etl | 文档评审通过 v0.3；整稿完成；审核人 吴昌骏（2026-11-30）；增量/归并/索引已实现并有离线测试 | `data-plane/etl/incremental`、`merge`、`index` | `tests/etl/test_bulk_incremental.py` |
| SPEC-COLL-001 | [数据源接入与合规准入](./collector/SPEC-COLL-001-数据源接入与合规准入.md) | collector | 设计修订 v0.6；整稿完成；审核人 吴昌骏（2026-11-30）；sources 准入校验已实现并有单元测试 | `data-plane/collector/sources` | `tests/unit/collector/test_source_registry.py` |
| SPEC-COLL-002 | [采集任务状态机与限速重试](./collector/SPEC-COLL-002-采集任务状态机与限速重试.md) | collector | 文档评审通过 v0.6；整稿完成；审核人 吴昌骏（2026-11-30）；scheduler 状态机与限速已实现并有单元测试 | `data-plane/collector/scheduler` | `tests/unit/collector/test_state_machine.py`、`tests/unit/collector/test_limiter.py` |
| SPEC-SRCH-001 | [ES 索引映射与分词策略](./search/SPEC-SRCH-001-ES索引映射与分词策略.md) | search | 文档评审通过 v0.9；同义词仅查询期生效；v0.9 对齐索引字段与响应期来源完整度派生；审核人 吴昌骏（2026-11-30）；索引构建与检索服务已实现 | `data-plane/etl/index`、`services/search-service` | `tests/etl/test_output_index.py`、`tests/bulk/test_local_index.py` |
| SPEC-SRCH-002 | [检索排序与分面规则](./search/SPEC-SRCH-002-检索排序与分面规则.md) | search | 文档评审通过 v0.8；相关性打分实现口径与配置落点已补（2026-12-29）；审核人 吴昌骏（2026-11-30）；search-service 已实现并有单元与真实 ES 验证 | `services/search-service` | `services/search-service/src/test/**` |
| SPEC-PORT-001 | [门户认领与审核流程](./portal/SPEC-PORT-001-门户认领与审核流程.md) | portal | 设计修订 v0.11；整稿完成；审核人 吴昌骏（2026-11-30）；门户、认领、维护与申诉已实现 | `services/scholar-service` | `services/scholar-service/src/test/java/com/asp/scholar/**` |
| SPEC-STAT-001 | [统计指标口径与共现网络](./stats/SPEC-STAT-001-统计指标口径与共现网络.md) | stats | v0.13：C2-02 任务与最小快照增量已确认；统计发布与查询已实现；本地验证通过，非作者复核随 PR 执行 | `services/stats-service`、`data-plane/etl/stats_snapshot.py` | `services/stats-service/src/test/**`、`tests/contract/test_c2_02_contracts.py` |
| SPEC-SEC-001 | [认证鉴权与权限模型](./security/SPEC-SEC-001-认证鉴权与权限模型.md) | security | 设计修订 v1.1：开放匿名自助注册（`register` 操作、注册即登录、默认零权限、重名 409、注册限流与开关）；审核人 吴昌骏（2026-12-27）；本地测试通过，公网发布见 AUTH-REG-01 交接 | `services/auth-service`, `services/gateway` | `services/auth-service/src/test/java/com/asp/auth/**`、`services/gateway/src/test/java/com/asp/gateway/api/GatewaySecurityTest.java` |
| SPEC-ADM-001 | [数据治理与审计](./admin/SPEC-ADM-001-数据治理与审计.md) | admin | 设计修订 v1.2；审核人 吴昌骏（2026-11-30）；治理、审计、权限与数据源只读已实现 | `services/admin-service` | `services/admin-service/src/test/java/com/asp/admin/**` |
| SPEC-INN-001 | [创新项能力与验收规则](./innovation/SPEC-INN-001-创新项能力与验收规则.md) | innovation | 文档评审通过 v0.6；整稿完成；审核人 吴昌骏（2026-11-30）；九项能力已分布于 output/scholar/stats/admin 服务实现，验收记录按服务测试报告归档 | `services/**`、`data-plane/analytics`（预留扩展目录） | `services/stats-service/src/test/**`、`services/output-service/src/test/**`、`services/scholar-service/src/test/**`、`services/admin-service/src/test/**` |

## 规范—代码—测试对应关系表

C2-03 A 组任务负责人雷俊杰。任务分支接续：COLL-001/002 的四类合成来源/分页/重试复现位于 `data-plane/collector/bulk.py`；ETL-001/002/003 的事务候选缓存、署名、跨任务重投、增量与报告位于 `data-plane/etl/merge`、`data-plane/etl/incremental`。新增测试 `tests/etl/test_bulk_incremental.py`、可选真实 ES `tests/etl/test_bulk_es_live.py`；质量与本地运行边界见 [C2-03 交接](../docs/10-过程记录/交接/C2-03-20261217-A组交接.md)。阈值、指纹 v1、公开契约和业务 DDL 未变；真实 ES 实跑仍缺环境。

修订说明（2026-12-17，吴昌骏）：追加 C2-03 实现—测试入口，本次不修改规范行为规则或登记人工验收。

代码与测试路径按各任务实际交付登记，已执行项附验证日期和证据，其余条目保留原阶段状态。

| SPEC 编号 | 规范版本 | 代码路径 | 测试路径 | 覆盖率 | 最后校验 |
| --- | --- | --- | --- | --- | --- |
| SPEC-ETL-001 | v0.9 | `data-plane/etl/clean/**`、`data-plane/etl/merge/repair.py`（已实现）；来源完整度读模型 `services/output-service/src/main/java/com/asp/output/application/ReadOutputs.java` | `tests/unit/etl/test_clean.py`、`tests/unit/etl/test_repair.py`、`services/output-service/src/test/java/com/asp/output/application/ReadOutputsTest.java` | `etl.clean` 行覆盖 100.00%、`etl.disambig` 100.00%（2026-12-29 pytest --cov）；字段口径随数据库基线与迁移脚本管理 | 2026-12-29 R12 日期年份可信上限；Python 同范围回归 230 通过、10 跳过；Maven 全量通过 |
| SPEC-ETL-002 | v0.6 | `data-plane/etl/dedup/**`、`disambig/**`（已实现） | `tests/unit/etl/test_dedup.py`、`tests/unit/etl/test_disambig.py`、`tests/etl/test_merge.py` | `etl.disambig` 行覆盖 100.00%（2026-12-29 pytest --cov）；去重未纳入 CI 门禁 | 2026-12-29 Python 回归通过 |
| SPEC-ETL-003 | v0.3 | `data-plane/etl/incremental/**`、`merge/**`、`index/**`（已实现） | `tests/etl/test_bulk_incremental.py`、`tests/etl/test_merge.py`、`tests/etl/test_output_index.py` | 以 CI 覆盖率报告与测试记录为准 | 2026-12-29 Python 回归通过；真实 ES/MySQL 联调按 C2-03 交接 |
| SPEC-COLL-001 | v0.6 | `data-plane/collector/sources/**`（已实现） | `tests/unit/collector/test_source_registry.py`、`tests/unit/etl/test_adapters.py` | 以 CI 覆盖率报告与测试记录为准 | 2026-12-29 Python 回归通过；真实源采集仍按采集前门禁 |
| SPEC-COLL-002 | v0.6 | `data-plane/collector/scheduler/**`（已实现） | `tests/unit/collector/test_state_machine.py`、`tests/unit/collector/test_limiter.py` | 以 CI 覆盖率报告与测试记录为准 | 2026-12-29 Python 回归通过 |
| SPEC-SRCH-001 | v0.9 | `data-plane/etl/index/**`（已实现）、`services/search-service/**`、`docs/05-构件设计/database/es/mappings/*.template.json` | `tests/etl/test_output_index.py`、`tests/bulk/test_local_index.py`、`services/search-service/src/test/java/com/asp/search/**` | 以 CI 覆盖率报告与测试记录为准 | 2026-12-29 字段口径核对、search-service 24 项与本地索引测试通过 |
| SPEC-SRCH-002 | v0.8 | `services/search-service/**`（已实现，含可配置 `function_score` 相关性打分） | `services/search-service/src/test/**`（`RankingConfigTest`、`ElasticsearchOutputIndexTest` 等） | 以 CI 覆盖率报告与测试记录为准 | 2026-12-29 search-service 24 项通过；真实 ES 默认/改配置两组排序复核一致 |
| SPEC-PORT-001 | v0.11 | `services/scholar-service/**`（已实现，含 C2-05 六项维护操作） | `services/scholar-service/src/test/java/com/asp/scholar/**`；`apps/web/src/__tests__/profile-manage.spec.ts`、`workbench.spec.ts` | 维护服务 87.8%、写持久化 85.1%（C2-05 交接记录） | 2026-12-29 Maven 全量通过；2026-12-16 11 项门户 HTTP、4 项维护页回归通过；联调记录见交接与测试报告 |
| SPEC-STAT-001 | v0.15 | `services/stats-service/**`（C2-01 三项发布卷查询与 C2-02 四项操作）、`data-plane/etl/stats_snapshot.py` | `services/stats-service/src/test/**`（含 ForecastEvaluatorTest、StatsHttpTest）、`apps/web/src/__tests__/stats-timeline.spec.ts`、`tests/etl/test_f101_stats.py`、`tests/contract/test_c2_02_contracts.py` | 图/预测 100%，应用层 96.9%（C2-02 交接记录）；统计全范围见 stats-service 测试与覆盖率报告 | 2026-12-29 Maven 全量通过；2026-12-17 Maven 34 项、契约 3 项通过（C2-02 交接）；本轮 stats-service 41 项、前端相关 23 项、契约 3 项通过 |
| SPEC-SEC-001 | v1.1 | `services/auth-service/**`、`services/gateway/**`（认证五操作、注册与权限模型已实现） | `services/auth-service/src/test/java/com/asp/auth/**`、`services/gateway/src/test/java/com/asp/gateway/api/GatewaySecurityTest.java` | 以 JaCoCo 与测试报告为准 | 2026-12-27 AUTH-REG-01 auth-service 18 项、commons/gateway 通过 |
| SPEC-ADM-001 | v1.2 | `services/admin-service/**`（已实现）、`services/output-service/**`（成果纠正） | `services/admin-service/src/test/java/com/asp/admin/**`、`services/output-service/src/test/java/com/asp/output/application/CorrectionServiceTest.java` | 以 CI 覆盖率报告与测试记录为准 | 2026-12-29 Maven 全量通过 |
| SPEC-INN-001 | v0.7 | `services/stats-service/**`、`services/output-service/**`、`services/scholar-service/**`、`services/admin-service/**`（九项能力分布）；`data-plane/analytics/**` 未建立 | `services/stats-service/src/test/**`、`services/output-service/src/test/**`、`services/scholar-service/src/test/**`、`services/admin-service/src/test/**` | 以各服务测试与报告为准 | 2026-12-29 Maven 全量通过 |

修订说明（2026-12-17，雷俊杰）：同步 SPEC-STAT-001 v0.11、C2-02 实现与真实测试路径；本轮不更改其他任务的验收状态。

修订说明（2026-12-24，吴昌骏）：合入双组第二阶段代码后同步 SPEC-PORT-001 与 SPEC-STAT-001 的实现和测试入口；统计统一发布快照 ID 与不可变事实卷，前端维护测试入口改为 B 组页面回归。

修订说明（2026-12-27，吴昌骏）：按 AUTH-REG-01 将 SPEC-SEC-001 升 v1.1 并开放匿名自助注册；业务操作由 54 增至 55（认证 4→5），下方 2026-11-27 T-03 对齐结果中的四操作表述为历史记录，以 SPEC-SEC-001 v1.1 与契约包 v1.4 为准。

修订说明（2026-12-29，吴昌骏）：按代码与测试实际落点核对并更新规范清单与对应关系表；同步各 SPEC 版本、实现状态与真实代码/测试路径，修正失效路径（`tests/unit/search/test_rank.py`、`tests/unit/admin/**`、`tests/unit/innovation/**`、`tests/unit/etl/test_incremental.py`、`apps/web/src/__tests__/claim-admin-views.spec.ts` 等）；各规范行为条款未变，SPEC-SRCH-001 字段口径按索引模板与检索服务实现对齐。

## 评审规则

1. 规范必须明确三件事：**做什么（功能）/ 怎么做（接口、算法、约束）/ 做到什么程度（验收标准与度量）**；
2. 规范评审通过后方可进入编码；评审记录（评审人、意见、结论）附在 SPEC 文件末尾"评审记录"节；
3. 代码行为与规范不一致时 **以规范为准**；确需变更须先升级规范版本（修订历史留痕）；
4. 规范引用的接口一律以 `contracts/openapi/*.openapi.yaml` v1.0 的 `operationId` 为准，表名以 `docs/05-构件设计/database/schema.sql` 的 36 表为准，页面以 `docs/05-构件设计/ui/pages` 的 00～10 为准；需求落点见 [需求追溯矩阵](../docs/05-构件设计/需求追溯矩阵.md)。

## 2026-11-27 T-03 对齐结果

12 份规范按 54 个业务操作、36 张表和页面 00～10 建立对应关系，并列出验收测试位置。

| 对齐项 | 结果 |
| --- | --- |
| 认证与权限 | 认证固定为登录、刷新、退出、当前身份四个操作；安全域新增 SPEC-SEC-001，权限码四类与对象级授权统一模型 |
| 治理与审计 | 新增 SPEC-ADM-001，覆盖治理队列、预览与执行、恢复依据、审计 180 天与数据源只读校验 |
| 门户与认领 | SPEC-PORT-001 补门户维护、成果增改解除关联、补件与申诉四个申诉操作，审计统一落 `sys_audit_log` |
| 检索与统计 | 补机构、领域、关键词、来源完整度、多值 OR、分面、排序与分页参数；补路径、中心度、预测、相关成果与时间线口径 |
| 采集与增量 | 补任务四操作与分页；增量参数 P1～P7 写为定值，P1 落 `content_hash` 与 `out_source_record` |

### 收口核对表（对内记录）

| 项 | 现状 | 处理方式 |
| --- | --- | --- |
| 两份新增 SPEC 人工评审 | SPEC-SEC-001、SPEC-ADM-001 已由吴昌骏审核（2026-11-30） | 可进入编码 |
| 整稿与非作者复核 | 十份修订稿已按当前基线完成整稿；非作者复核记录见各文件 §6 | 各文件审核人吴昌骏（2026-11-30） |
| 实现与覆盖率 | 门户页面、Java 九个子模块、Python 数据面与本地 Compose 均已落地；四类核心模块行覆盖率 4/4 达标 | 验收以测试与覆盖率报告为准 |
| 采集前门禁 | 四源表登记、别名首批条目、权重校准、高频低频划分 | 门禁责任人为数据负责人、采集负责人、测试负责人，登记后启动真实采集 |
