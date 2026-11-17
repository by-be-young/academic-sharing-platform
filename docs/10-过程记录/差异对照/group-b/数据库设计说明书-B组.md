# B 组数据库设计说明书（构件设计阶段）

> **上游依据**：[课程任务书 二·（五）构件设计](../../../00-课程要求/01-任务书/任务书全文.md)；软件需求规格说明书-SRS **v2.2** §3.8 表 3-1、§7.3；[项目框架与架构设计 v1.1](../../../01-项目框架与架构设计.md) §6.1 领域模型、§6.2 核心表设计、§6.3 ES 索引、§6.4 缓存；6 份生效 SPEC（COLL-001/002、ETL-001/002、PORT-001、SRCH-001/002、STAT-001）；ADR-001（存储分离）、ADR-004（双写一致性）；B 组系统架构设计说明书（原分支归档，本仓未收录）。
> **下游文档**：构件设计评审材料、[05-构件设计 API 设计](../../../05-构件设计/api/)、功能实现阶段的 Flyway 迁移脚本、测试用例。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-15 | 吴文轩 / 评审时指派 | 首版：概念模型、24 张表逻辑模型、8 张核心表数据字典、索引与约束、ES 映射、缓存、容量与一致性设计；ER 图待 CodeArts 出图 |
| v0.2 | 2026-11-16 | 吴文轩 / 评审时指派 | 补入 CodeArts 终稿 E-R 图（24 表 / 27 关系）与横排附录 B；`VARCHAR` 统一 256；ES 映射口径定稿 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-15 | 吴文轩 | 建立数据库设计说明书；依据 SRS v2.2 表 3-1 与架构 §6.2 起底，AI 辅助起草，逐表人工核对 |
| 2026-11-16 | 吴文轩 | E-R 图改为 CodeArts 手绘终稿并嵌入（含横排附录 B）；`VARCHAR(255)`→`(256)` 全局统一；PDD 由 XeLaTeX 编译 |
| 2026-11-17 | 吕海齐（审核人，用户指定） | 用户授权阶段设计归档审核；已确认共同规则优先，剩余实施/验证项由吕海齐跟进，详见阶段审核任务卡 TASK-component-b-review-001 |

## 1. 范围与依据

本文是构件设计阶段**数据库设计**的主文档，交付：概念模型（E-R）、逻辑模型（表与字段）、物理设计（类型、约束、索引）、检索索引与缓存设计、迁移与容量约定。

### 1.1 不属于本文范围

| 事项 | 归属 |
| --- | --- |
| 接口路径、请求/响应字段 | `docs/05-构件设计/api/`（B-2 邹恒洲）与 `contracts/openapi/` |
| 事件载荷定义 | `contracts/events/`（待编写） |
| 领域模型的分析类图 | 需求分析阶段 `业务类图.png`；本文只做关系落库 |
| 业务规则本身（状态机、去重阈值） | SRS、SPEC；本文只做枚举与约束映射 |

### 1.2 依据版本

| 依据 | 版本 | 用途 |
| --- | --- | --- |
| SRS | **v2.2**（需求口径经用户确认） | 表 3-1 逻辑对象、DAT-001～006 |
| 架构设计 | v1.1 | §6.2 表清单与索引要点、§6.3 ES、§6.4 缓存 |
| SPEC-COLL-002 | v0.x | 采集六态、限速、重试、分片幂等 |
| SPEC-PORT-001 | v0.x | 认领状态、材料、审核、保留期 |
| SPEC-ETL-001/002 | v0.x | 归一化字段、去重与合并 |
| SPEC-SRCH-001/002 | v0.x | ES 映射、排序与分面 |
| SPEC-STAT-001 | v0.x | 统计指标口径 |

> 字段级约束以本文与后续 `contracts/schemas/` 为准；SRS 表 3-1 只给业务语义，不构成 DDL。

## 2. 命名与设计约定

| 项 | 约定 |
| --- | --- |
| 表前缀 | `sch_` 主数据、`out_` 成果、`col_` 采集、`clm_` 认领、`sta_` 统计、`sys_` 系统 |
| 主键 | `BIGINT UNSIGNED`，雪花 ID；关系表用组合主键或独立主键 + 唯一键 |
| 通用字段 | `created_at`/`updated_at`（DATETIME(3)）、`created_by`、`deleted`（逻辑删除）、`version`（乐观锁） |
| 时间 | 一律 **UTC** 存 `DATETIME(3)`；对外 ISO-8601；来源日期精度用 `date_precision` 表达 |
| 字符集 | `utf8mb4` / `utf8mb4_0900_ai_ci`；引擎 InnoDB |
| 命名 | 表名/字段名小写下划线；索引 `uk_`/`idx_` 前缀 |
| 外键 | **不建物理外键**，由应用层与 ETL 保证引用完整性（避免分库与批量导入阻塞） |
| 枚举 | 用 `VARCHAR` 存代码值，不用 MySQL ENUM（便于扩展与跨库迁移） |

## 3. 概念模型（E-R）

### 3.1 实体分组

| 组 | 实体 | 说明 |
| --- | --- | --- |
| 主数据 | 机构、领域、学者 | 学者与机构、领域均为多对多（关系表） |
| 成果 | 成果（公共）+ 论文/专利/项目/获奖（四类扩展） | **公共主表 + 类型扩展表**：公共属性在 `out_output`，类型属性下沉到四张扩展表 |
| 关系 | 成果-学者（署名）、成果-领域 | 署名关系带 `role`、`author_order`、`affiliation_raw` |
| 追溯 | 来源引用、更新记录 | 归并后保留多来源，变更留依据 |
| 采集 | 数据源、采集任务、分片日志 | 任务与分片为组合关系（分片依附任务） |
| 认领 | 认领申请、审核决定 | 申请与审核决定一对多，历史保留 |
| 系统 | 账号、角色、用户角色、审计日志 | 账号与学者档案分离 |
| 派生 | 统计快照、发件箱 | 统计按日快照；Outbox 支撑一致性 |

### 3.2 关键关系与基数

| 关系 | 基数 | 落地方式 |
| --- | --- | --- |
| 学者—机构 | N:1（可空） | `sch_scholar.institution_id` |
| 学者—领域 | M:N | `sch_scholar_field` |
| 成果—学者（署名） | M:N，带角色与顺序 | `out_output_author`（唯一键 `output_id+scholar_id+role`） |
| 成果—领域 | M:N | `out_output_field` |
| 成果—类型扩展 | 1:1（按类型） | 四张扩展表主键即 `output_id` |
| 成果—来源引用 | 1:N | `out_source_ref`（归并后保留多条） |
| 数据源—采集任务 | 1:N | `col_task.source_id` |
| 采集任务—分片 | 1:N（组合） | `col_task_log.task_id`，逻辑删除不物理级联 |
| 认领申请—审核决定 | 1:N | `clm_claim_review.claim_id` |
| 认领申请—前次申请 | 0..1 自关联 | `previous_application_id` |

### 3.3 E-R 图

![数据库 E-R 图（CodeArts 绘制，24 表 / 27 条关系）](../../../05-构件设计/database/model/er-diagram-final.png)

> 图幅较大，正文按页宽缩放；PDF 的**附录 B** 另附横排大图（A4 横向、宽占满），也可查看 `model/er-diagram-final.png`。

读图要点：

- **24 张表**：主数据 4（机构、学者、学术领域、学者-领域）、成果 6（成果主表、署名关系、成果-领域、来源引用、更新记录、统计快照）、采集与成果扩展 8（四类扩展、登录账号、审计日志、发件箱、角色）、采集与认领 6（数据源、采集任务、分片日志、认领申请、审核决定、账号-角色）；
- **关系 27 条**：18 条核心关联 + 2 条角色关联 + 3 条自关联 + 4 条泛化；
- **泛化**：论文/专利/项目/获奖四张扩展表以**空心三角**指向学术成果主表，扩展表主键 `output_id` 同时是外键；
- **自关联**：机构 `parent_id`、学术领域 `parent_code`、认领申请 `previous_application_id`，父端标 `0..1`；
- **弱引用**：更新记录 `target_id`、统计快照 `scope_id` 指向对象类型不固定，标 `0..1`；
- 图源文件：`model/src/数据库ER图.svg`（CodeArts 导出，可编辑矢量）；该版本不支持工程包导出。

## 4. 逻辑模型（表清单）

共 24 张表，其中**任务书点名的 8 类核心表**见 §5 数据字典。

| 组 | 表 | 说明 | 主键 |
| --- | --- | --- | --- |
| 主数据 | `sch_institution` | 机构 | id |
| 主数据 | `sch_field` | 学术领域（分类树） | id |
| 主数据 | `sch_scholar` | 学者档案 | id |
| 主数据 | `sch_scholar_field` | 学者-领域 | (scholar_id, field_id) |
| 成果 | `out_output` | 成果公共主表（类型判别） | id |
| 成果 | `out_paper` | 论文扩展 | output_id |
| 成果 | `out_patent` | 专利扩展 | output_id |
| 成果 | `out_project` | 项目扩展 | output_id |
| 成果 | `out_award` | 获奖扩展 | output_id |
| 关系 | `out_output_author` | 成果-学者署名关系 | id |
| 关系 | `out_output_field` | 成果-领域 | (output_id, field_id) |
| 追溯 | `out_source_ref` | 来源引用（快照证据） | id |
| 追溯 | `out_update_record` | 更新记录 | id |
| 采集 | `col_source` | 数据源登记 | id |
| 采集 | `col_task` | 采集任务（六态） | id |
| 采集 | `col_task_log` | 分片执行日志 | id |
| 认领 | `clm_claim_request` | 认领申请 | id |
| 认领 | `clm_claim_review` | 审核决定 | id |
| 系统 | `sys_user` | 登录账号 | id |
| 系统 | `sys_role` | 角色 | id |
| 系统 | `sys_user_role` | 账号-角色 | (user_id, role_id) |
| 系统 | `sys_audit_log` | 管理操作审计 | id |
| 派生 | `sta_metric_daily` | 统计指标日快照 | id |
| 派生 | `sys_outbox` | 事务性发件箱 | id |

> 完整字段定义见 `sql/V1__init_schema.sql` 与 `model/asp-schema.dbml`（两者同源，改动须同步）。

## 5. 数据字典（8 类核心表）

### 5.1 学者 `sch_scholar`

| 字段 | 类型 | 空 | 默认 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | — | PK | 雪花 ID |
| name | VARCHAR(128) | N | — |  | 展示名，人工可改 |
| name_original | VARCHAR(256) | Y | NULL |  | 源站原文姓名（ETL-001 R2） |
| name_norm | VARCHAR(256) | N | — | idx_name_norm | 归一化姓名，消歧输入 |
| orcid | VARCHAR(32) | Y | NULL | uk_scholar_orcid | 外部标识 |
| external_ids | JSON | Y | NULL |  | 其它标识（DBLP、OpenAlex ID） |
| institution_id | BIGINT UNSIGNED | Y | NULL | idx_institution | 主机构，可空（未解析时为空） |
| title | VARCHAR(64) | Y | NULL |  | 职称 |
| homepage | VARCHAR(512) | Y | NULL |  | 主页 |
| created_at / updated_at | DATETIME(3) | N | 当前时间 |  | UTC |
| created_by | BIGINT UNSIGNED | Y | NULL |  | 创建人 |
| deleted | TINYINT(1) | N | 0 |  | 逻辑删除 |
| version | INT | N | 0 |  | 乐观锁 |

### 5.2 机构 `sch_institution`

| 字段 | 类型 | 空 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | PK | 雪花 ID |
| name | VARCHAR(256) | N |  | 规范名 |
| name_norm | VARCHAR(256) | N | uk_institution_norm | 归一化名，查重与匹配 |
| name_en | VARCHAR(256) | Y |  | 英文名 |
| aliases | JSON | Y |  | 别名数组（ETL-001 R3） |
| country | CHAR(2) | Y | idx_country | ISO 3166-1 |
| parent_id | BIGINT UNSIGNED | Y | idx_parent | 上下级机构 |
| 通用字段 |  |  |  | 同 §5.1 |

### 5.3 学术领域 `sch_field`

| 字段 | 类型 | 空 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | PK |  |
| code | VARCHAR(32) | N | uk_field_code | 领域代码 |
| name | VARCHAR(128) | N |  | 名称 |
| parent_code | VARCHAR(32) | Y | idx_parent_code | 父领域，**最多三级**（TBD-09 已关闭） |
| level | TINYINT | N |  | 1/2/3 |
| category_version | VARCHAR(16) | N | idx_version_level | 分类版本，升级**不覆盖历史** |
| source_tag | VARCHAR(64) | Y |  | 源标签映射 |
| 通用字段 |  |  |  |  |

### 5.4 学术成果 `out_output`

| 字段 | 类型 | 空 | 默认 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | — | PK | 统一成果标识 |
| output_type | VARCHAR(16) | N | — | idx_type_publish_date | paper/patent/project/award |
| title | VARCHAR(512) | N | — |  | 展示标题 |
| title_norm | VARCHAR(512) | Y | NULL | idx_title_norm | 归一化标题，**不覆盖展示标题** |
| doi | VARCHAR(128) | Y | NULL | uk_output_doi | 论文 DOI，归并去重依据之一 |
| publish_date | DATE | Y | NULL | idx_type_publish_date | 相关日期（含义随类型） |
| date_precision | VARCHAR(8) | N | 'day' |  | day/month/year/unknown，**不补造** |
| primary_source_id | BIGINT UNSIGNED | Y | NULL | idx_source | 首发来源 |
| language | CHAR(8) | Y | NULL |  | BCP-47 |
| deleted | TINYINT(1) | N | 0 |  | 合并后置 1 并指向主记录（ADR-001/ETL-002） |
| version | INT | N | 0 |  | 乐观锁 |

### 5.5 成果-学者署名 `out_output_author`

| 字段 | 类型 | 空 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | PK |  |
| output_id | BIGINT UNSIGNED | N | uk_output_scholar_role | 成果 |
| scholar_id | BIGINT UNSIGNED | N | uk_output_scholar_role, idx_scholar_id | 学者 |
| role | VARCHAR(16) | N | uk_output_scholar_role | author/inventor/leader/winner |
| author_order | SMALLINT | Y |  | 仅论文有顺序；缺失不推断 |
| affiliation_raw | VARCHAR(256) | Y |  | 署名单位原文 |
| institution_id | BIGINT UNSIGNED | Y | idx_institution | 署名单位归一结果，供机构排名 |

### 5.6 认领申请 `clm_claim_request`

| 字段 | 类型 | 空 | 默认 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | — | PK |  |
| scholar_id | BIGINT UNSIGNED | N | — | idx_scholar_status | **目标**学者档案 |
| applicant_user_id | BIGINT UNSIGNED | N | — | idx_applicant | **申请人**账号（与目标分离） |
| status | VARCHAR(24) | N | — | idx_status_submitted | submitted/verifying/pending_review/**pending_conditions**/expired/approved/rejected |
| material_refs | JSON | Y | NULL |  | 证明材料引用（OBS），保留至审核结束 +90 天 |
| submitted_at | DATETIME(3) | N | — | idx_status_submitted |  |
| verified_at / reviewed_at | DATETIME(3) | Y | NULL |  |  |
| reviewer_id | BIGINT UNSIGNED | Y | NULL |  | 审核人，**禁止等于申请人** |
| reject_reason | VARCHAR(512) | Y | NULL |  |  |
| previous_application_id | BIGINT UNSIGNED | Y | NULL |  | 驳回后新建申请指向原单 |
| idempotency_key | VARCHAR(64) | Y | NULL | uk_claim_idem | 重复提交幂等 |

### 5.7 采集任务 `col_task`

| 字段 | 类型 | 空 | 默认 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | — | PK |  |
| source_id | BIGINT UNSIGNED | N | — | idx_source_status | 来源（登记版本随任务记录） |
| scope | JSON | Y | NULL |  | 范围描述 |
| window_start / window_end | DATETIME(3) | Y | NULL |  | 时间窗口 |
| status | VARCHAR(16) | N | 'pending' |  | pending/running/success/failed/retrying/stopped（**六态**） |
| progress_done / progress_total | INT | N | 0 |  | 粗粒度进度（30s 或 10% 上报） |
| retry_count | TINYINT | N | 0 |  | 重试次数（上限 3，可配置） |
| result_code | VARCHAR(24) | Y | NULL |  | success/**partial_success**（结果语义，非第七态） |
| fail_reason | VARCHAR(512) | Y | NULL |  |  |
| idempotency_key | VARCHAR(64) | Y | NULL | uk_idempotency | 创建幂等 |
| started_at / finished_at / stopped_at | DATETIME(3) | Y | NULL |  | 停止留痕 |
| stop_reason | VARCHAR(256) | Y | NULL |  |  |
| operator_id | BIGINT UNSIGNED | Y | NULL |  |  |

### 5.8 审计日志 `sys_audit_log`

| 字段 | 类型 | 空 | 约束/索引 | 说明 |
| --- | --- | --- | --- | --- |
| id | BIGINT UNSIGNED | N | PK |  |
| operator_id | BIGINT UNSIGNED | Y | idx_operator_created_at | 系统任务为空 |
| action | VARCHAR(64) | N |  | 动作代码 |
| resource_type / resource_id | VARCHAR(32) / BIGINT | N / Y | idx_resource | 操作对象 |
| result | VARCHAR(16) | N |  | success/failure |
| detail | JSON | Y |  | 变更前后摘要 |
| ip | VARCHAR(45) | Y |  |  |
| created_at | DATETIME(3) | N | idx_operator_created_at | 保留 180 天 |

> 其余表（四类扩展、来源引用、更新记录、分片日志、审核决定、账号角色、统计快照、Outbox）字段见 `sql/V1__init_schema.sql`。

## 6. 索引与约束设计

| 设计点 | 做法 | 理由 |
| --- | --- | --- |
| 唯一键 | 机构归一化名、领域代码、成果 DOI、采集幂等键、分片 `taskId+shardId`、认领幂等键 | 对应 ETL-001/002、COLL-002 §2.2 B、PORT-001 |
| 组合索引 | `(output_type, publish_date)`、`(status, submitted_at)`、`(source_id, status)`、`(metric_code, scope_type, scope_id, stat_date)` | 覆盖检索/列表/统计的主查询 |
| 顺序 | 等值列在前、范围列在后；高频过滤列优先 | 避免回表 |
| 前缀索引 | `title_norm` 长文本仅建普通索引，模糊检索走 ES | MySQL 不承担全文检索 |
| 外键 | 不建物理外键 | 批量 ETL 与分库迁移友好；一致性由应用 + 校验脚本保证 |
| 逻辑删除 | `deleted` 标记，查询默认过滤 | 合并/回滚可恢复（ETL-002） |
| 乐观锁 | `version` 列 + 更新带版本条件 | 认领并发审核拒绝后到者（PORT-001） |

## 7. 检索索引设计（ES）

> 本节字段级映射与分词已独立成文：[`es/index-mapping.md`](../../../05-构件设计/database/es/index-mapping.md)，三份模板见 `es/mappings/`。本节只保留与库表对应关系的摘要。

| 索引（别名） | 用途 | 关键字段与类型 |
| --- | --- | --- |
| `asp_outputs` | 成果检索 | `title`(text, ik_max_word, boost 3)、`abstract`(text)、`keywords`(keyword)、`authors.name`(text)、`institutions.name`(text)、`fields.code`(keyword)、`type`(keyword)、`publish_year`(integer)、`citation_count`(integer)、`venue`(text) |
| `asp_scholars` | 学者检索 | `name`(text, ik + 拼音)、`institution`(text)、`fields`(keyword)、`output_count`(integer)、`citation_sum`(integer) |
| `asp_institutions` | 机构检索 | `name`(text)、`name_en`(text)、`aliases`(keyword)、`country`(keyword)、`output_count`(integer) |

设计要点：

- **别名机制**：写 `asp_outputs_vN`、读 `asp_outputs`，重建零停机（ADR-001、SRS DAT-004）；
- **分词**：建索引 `ik_max_word` + 查询 `ik_smart`；人名/机构启用自定义词典与同义词；
- **分面**：`type`、`fields.code`、`publish_year`(histogram)、`institutions.id` 配 `keyword` + `doc_values`；
- **权威性**：ES 不存权限字段，授权判断回 MySQL（SRS DAT-004）。

> 归属已确认：ES 映射与分词由数据库设计负责人（吴文轩）交付，见 `es/index-mapping.md` 与 `es/mappings/*.json`。

## 8. 缓存设计

| 键 | 内容 | 策略 |
| --- | --- | --- |
| `asp:field:tree` | 学科分类树 | 全量缓存，管理端变更主动失效 |
| `asp:rank:{scope}:{period}:{page}` | 排行榜 | TTL 10 min + 每日离线重算 |
| `asp:search:facet:{queryHash}` | 分面聚合结果 | TTL 5 min |
| `asp:scholar:portal:{id}` | 门户聚合视图 | TTL 30 min，成果变更时失效 |
| `asp:idem:{eventId}` | 消费幂等键 | SETNX + TTL 24h |
| `asp:ratelimit:{ip\|uid}:{api}` | 限流计数 | 滑动窗口，网关执行 |

三原则：只缓存读多写少派生数据；空值短 TTL 兜底穿透；不一致时以 MySQL 为准（Cache-Aside）。

## 9. 容量与性能估算

| 项 | 估算 | 说明 |
| --- | --- | --- |
| 成果主表 | 100 万行（去重前口径） | 验收演示按任务书 1 万条，容量按 100 万规划 |
| 每行主表 | ~1.2 KB | 标题/日期/类型/来源 |
| 扩展表 | 论文 ~60%、专利 ~10%、项目 ~20%、获奖 ~10% | 按调研比例估算 |
| 署名关系 | 平均 4 条/成果 ≈ 400 万行 | 主导出量，按 `output_id`、`scholar_id` 双向索引 |
| 来源引用 | ≥ 1 条/成果，归并后 1.5 条 ≈ 150 万行 | 追溯用，冷数据可归档 |
| 单表容量建议 | 超过 5000 万行再考虑分表；一期不需要 | 分片日志按月归档 |
| 关键查询目标 | 检索 P95 < 500 ms；分面 < 800 ms | 目标值，待压测（SRS §7.3.3） |

## 10. 一致性与事务

| 场景 | 设计 |
| --- | --- |
| 业务写入 + 事件发布 | 同事务写业务表与 `sys_outbox`，投递器轮询发送（ADR-004） |
| 事件重复/乱序 | 消费端幂等键 + `version` 防旧覆盖新 |
| 索引重建 | 事务库 + OBS 快照可重建 ES；旧物理索引保留 7 天 |
| 合并/去重 | 被合并记录 `deleted=1` 并指向主记录，可回滚；保留来源引用（ETL-002） |
| 认领并发 | 乐观锁 + 状态机；同一申请不允许两次有效决定 |
| 分片重复执行 | 唯一键 `(task_id, shard_id)` + 幂等写入 |

## 11. 迁移与版本管理

- 工具：**Flyway**，脚本命名 `V<版本>__<描述>.sql`，禁止手工改线上库；
- 初始版本：`V1__init_schema.sql`（本文件同目录 `sql/`）；
- 规则：只追加、不回改已执行脚本；破坏性变更走「新增列 → 双写 → 回填 → 删列」；
- 环境：本地 Docker MySQL 8.0 → 演示环境 RDS for MySQL 8.0（架构 §10）。

## 12. 需求追溯

| 表 | 需求/SPEC | 说明 |
| --- | --- | --- |
| `sch_scholar`、`sch_institution`、`sch_field` | SRS DAT-001；ETL-001 R2/R3/R6 | 主数据与归一化 |
| `out_output` + 四类扩展 | SRS DAT-001～003；AGENTS §4 | 公共主表 + 类型扩展 |
| `out_output_author` | SRS DAT-001；PORT-001 | 署名与机构排名 |
| `out_source_ref` | SRS DAT-002；COL-005 | 来源可追溯 |
| `out_update_record` | SRS ETL-005/006；DAT-006 | 变更留痕 |
| `col_source`、`col_task`、`col_task_log` | SPEC-COLL-001/002；SRS COL-001～007 | 采集与分片 |
| `clm_claim_request`、`clm_claim_review` | SPEC-PORT-001；SRS PORT-002～007 | 认领与审核 |
| `sys_audit_log` | SRS ADM-002 | 审计 |
| `sta_metric_daily` | SPEC-STAT-001；SRS STAT-001～005 | 统计快照 |
| `sys_outbox` | ADR-004；SRS DAT-006 | 一致性 |

## 13. 待确认项与风险

| # | 事项 | 决策角色 |
| --- | --- | --- |
| 1 | **模型文件形态**：已按 dbml + `V1__init_schema.sql` 交付，现有模型按阶段归档；TODO:待确认是否补 CodeArts 工程包，负责人吕海齐 | B-1 吕海齐 |
| 2 | ES 映射的字段口径复核（nested/object、pinyin 插件、同义词词典） | 检索负责人 |
| 3 | 项目金额暂不采集，字段允许为空；源级许可由吕海齐确认后再启用 | 数据负责人 |
| 4 | 确认阶段设计使用 `material_refs` JSON，材料二进制与公开字段隔离 | B-1 + 本人 |
| 5 | 确认一期采用日级快照，小时级不纳入本阶段 | 统计负责人 |
| 6 | TODO:待冻结后完成 A/B 差异对照，负责人吕海齐 | 组长 |

风险：`out_output_author` 是最大表（约 400 万行），机构排名查询需走统计快照而非实时聚合；否则 P95 难达标。

---

## 附录 A：交付物清单

| 交付物 | 路径 |
| --- | --- |
| 本说明书 | `docs/05-构件设计/database/数据库设计说明书.md`（+ `.tex`/`.pdf`） |
| 模型文件（dbml） | `docs/05-构件设计/database/model/asp-schema.dbml` |
| DDL | `docs/05-构件设计/database/sql/V1__init_schema.sql` |
| E-R 图 | `docs/05-构件设计/database/model/er-diagram-final.png`（CodeArts 导出，24 表 / 27 关系） |
| ES 映射说明 | `docs/05-构件设计/database/es/index-mapping.md` |
| ES 索引模板 | `docs/05-构件设计/database/es/mappings/asp_outputs.template.json` 等 3 份 |
