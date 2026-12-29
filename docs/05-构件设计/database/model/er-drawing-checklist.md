# CodeArts 类图绘制清单（数据库 E-R 图）
> 由 `asp-schema.dbml` 自动生成，共 24 张表、217 个属性。
> 每张表对应一个 **Class**，表头的中文名作类名、英文名写在描述或类下小字；属性按下列逐行填入属性对话框。
> 列与 CodeArts 属性面板一一对应：名称 / 别名 / 描述 / 范围 / 类型 / 初始值 / 静态 / 继承自 / 构造型。

## 通用约定

| 项 | 统一取值 |
| --- | --- |
| 范围（可见性） | 一律 **Private**（图上显示 `-`） |
| 别名 | 留空（显示 `--`） |
| 初始值 | 留空 |
| 静态 | False |
| 继承自 | 留空 |
| 构造型 | 只填 `PK` / `FK` / `UK`；组合键写 `PK,FK`（不支持多值时填 FK，描述里写“联合主键之一”） |
| 类型 | 用 CodeArts 下拉里的 Java 类型，按等号右边填：BIGINT=`long`、INT=`int`、SMALLINT=`short`、TINYINT 布尔=`boolean`、TINYINT 数值=`short`、VARCHAR/TEXT/CHAR=`string`、DECIMAL=`double`、JSON=`object`、DATETIME/DATE=`string` |

> 为什么日期用 string：下拉里没有日期类型，用 string 存 ISO-8601（与 SRS「ISO-8601 传输」一致）；DDL 里仍是 `DATE`/`DATETIME(3)`，以 SQL 文件为准。

## 关系（20 条，用「关联」线画）

| # | 子表 | 主表 | 多重性（子端 : 主端） |
| --- | --- | --- | --- |
| 1 | 论文扩展（out_paper） | 学术成果（公共）（out_output） | 0..* : 1 |
| 2 | 专利扩展（out_patent） | 学术成果（公共）（out_output） | 0..* : 1 |
| 3 | 项目扩展（out_project） | 学术成果（公共）（out_output） | 0..* : 1 |
| 4 | 获奖扩展（out_award） | 学术成果（公共）（out_output） | 0..* : 1 |
| 5 | 成果-学者署名（out_output_author） | 学术成果（公共）（out_output） | 0..* : 1 |
| 6 | 成果-学者署名（out_output_author） | 学者档案（sch_scholar） | 0..* : 1 |
| 7 | 成果-领域（out_output_field） | 学术成果（公共）（out_output） | 0..* : 1 |
| 8 | 成果-领域（out_output_field） | 学术领域（sch_field） | 0..* : 1 |
| 9 | 来源引用（out_source_ref） | 学术成果（公共）（out_output） | 0..* : 1 |
| 10 | 来源引用（out_source_ref） | 数据源登记（col_source） | 0..* : 1 |
| 11 | 学者档案（sch_scholar） | 机构（sch_institution） | 0..* : 1 |
| 12 | 学者-领域（sch_scholar_field） | 学者档案（sch_scholar） | 0..* : 1 |
| 13 | 学者-领域（sch_scholar_field） | 学术领域（sch_field） | 0..* : 1 |
| 14 | 采集任务（col_task） | 数据源登记（col_source） | 0..* : 1 |
| 15 | 采集分片日志（col_task_log） | 采集任务（col_task） | 0..* : 1 |
| 16 | 认领申请（clm_claim_request） | 学者档案（sch_scholar） | 0..* : 1 |
| 17 | 认领申请（clm_claim_request） | 登录账号（sys_user） | 0..* : 1 |
| 18 | 认领审核决定（clm_claim_review） | 认领申请（clm_claim_request） | 0..* : 1 |
| 19 | 更新记录（out_update_record） | 学术成果（公共）（out_output） | 0..* : 1 |
| 20 | 统计日快照（sta_metric_daily） | 机构（sch_institution） | 0..* : 1 |

> 四张扩展表（论文/专利/项目/获奖）对 `out_output` 用 **泛化**（空心三角指向父类），不用关联。

## 机构（`sch_institution`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | 雪花 ID |
| name | Private | VARCHAR(256) | string | -- | 机构规范名 |
| name_norm | Private | VARCHAR(256) | string | -- | 归一化名，用于查重 |
| name_en | Private | VARCHAR(256) | string | -- | -- |
| aliases | Private | JSON | object | -- | 别名数组，ETL-001 R3 |
| country | Private | CHAR(2) | string | -- | ISO 3166-1 alpha-2 |
| parent_id | Private | BIGINT | long | -- | 上下级机构 |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| deleted | Private | TINYINT(1) | boolean | -- | -- |
| version | Private | INT | int | -- | -- |

## 学术领域（`sch_field`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| code | Private | VARCHAR(32) | string | -- | 领域代码 |
| name | Private | VARCHAR(128) | string | -- | -- |
| parent_code | Private | VARCHAR(32) | string | -- | 父领域代码，最多三级 |
| level | Private | TINYINT | short | -- | -- |
| category_version | Private | VARCHAR(16) | string | -- | 分类体系版本，升级不覆盖历史 |
| source_tag | Private | VARCHAR(64) | string | -- | 源分类标签映射 |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| deleted | Private | TINYINT(1) | boolean | -- | -- |
| version | Private | INT | int | -- | -- |

## 学者档案（`sch_scholar`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| name | Private | VARCHAR(128) | string | -- | 展示名 |
| name_original | Private | VARCHAR(256) | string | -- | 原文姓名，ETL-001 R2 |
| name_norm | Private | VARCHAR(256) | string | -- | 归一化姓名 |
| orcid | Private | VARCHAR(32) | string | -- | 外部标识，可为空 |
| external_ids | Private | JSON | object | -- | 其它外部标识 |
| institution_id | Private | BIGINT | long | FK | 主机构，可空 |
| title | Private | VARCHAR(64) | string | -- | 职称 |
| homepage | Private | VARCHAR(512) | string | -- | -- |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| created_by | Private | BIGINT | long | -- | -- |
| deleted | Private | TINYINT(1) | boolean | -- | -- |
| version | Private | INT | int | -- | -- |

## 学者-领域（`sch_scholar_field`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| scholar_id | Private | BIGINT | long | FK | -- |
| field_id | Private | BIGINT | long | FK | -- |
| is_primary | Private | TINYINT(1) | boolean | -- | -- |

## 学术成果（公共）（`out_output`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| output_type | Private | VARCHAR(16) | string | -- | paper/patent/project/award |
| title | Private | VARCHAR(512) | string | -- | -- |
| title_norm | Private | VARCHAR(512) | string | -- | 归一化标题，不覆盖展示标题 |
| doi | Private | VARCHAR(128) | string | -- | 论文 DOI，可空 |
| publish_date | Private | DATE | string | -- | 相关日期，精度见 date_precision |
| date_precision | Private | VARCHAR(8) | string | -- | day/month/year/unknown |
| primary_source_id | Private | BIGINT | long | -- | 首发数据源 |
| language | Private | CHAR(8) | string | -- | BCP-47 |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| created_by | Private | BIGINT | long | -- | -- |
| deleted | Private | TINYINT(1) | boolean | -- | 合并后逻辑删除，指向主记录 |
| version | Private | INT | int | -- | -- |

## 论文扩展（`out_paper`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| output_id | Private | BIGINT | long | PK,FK | 与 out_output 一对一 |
| venue | Private | VARCHAR(256) | string | -- | 期刊/会议 |
| volume | Private | VARCHAR(32) | string | -- | -- |
| issue | Private | VARCHAR(32) | string | -- | -- |
| pages | Private | VARCHAR(64) | string | -- | -- |
| abstract | Private | TEXT | string | -- | -- |
| keywords | Private | JSON | object | -- | -- |
| citation_count | Private | INT | int | -- | 可用引用指标，非真实性证明 |
| citation_source | Private | VARCHAR(32) | string | -- | -- |

## 专利扩展（`out_patent`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| output_id | Private | BIGINT | long | PK,FK | -- |
| patent_no | Private | VARCHAR(64) | string | -- | -- |
| applicant | Private | VARCHAR(256) | string | -- | -- |
| inventors | Private | JSON | object | -- | -- |
| filing_date | Private | DATE | string | -- | -- |
| grant_date | Private | DATE | string | -- | -- |
| legal_status | Private | VARCHAR(32) | string | -- | -- |

## 项目扩展（`out_project`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| output_id | Private | BIGINT | long | PK,FK | -- |
| project_no | Private | VARCHAR(64) | string | -- | -- |
| leader_name | Private | VARCHAR(128) | string | -- | -- |
| institution_id | Private | BIGINT | long | -- | 依托机构 |
| category | Private | VARCHAR(64) | string | -- | -- |
| start_date | Private | DATE | string | -- | -- |
| end_date | Private | DATE | string | -- | -- |
| amount | Private | DECIMAL(18,2) | double | -- | 暂不采集（保留列） |

## 获奖扩展（`out_award`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| output_id | Private | BIGINT | long | PK,FK | -- |
| award_name | Private | VARCHAR(256) | string | -- | -- |
| award_level | Private | VARCHAR(64) | string | -- | -- |
| awarding_body | Private | VARCHAR(256) | string | -- | -- |
| award_year | Private | SMALLINT | short | -- | -- |
| institution_id | Private | BIGINT | long | -- | 机构获奖时填写，可不关联学者 |

## 成果-学者署名（`out_output_author`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| output_id | Private | BIGINT | long | FK | -- |
| scholar_id | Private | BIGINT | long | FK | -- |
| role | Private | VARCHAR(16) | string | -- | author/inventor/leader/winner |
| author_order | Private | SMALLINT | short | -- | 仅论文有顺序，缺失不推断 |
| affiliation_raw | Private | VARCHAR(256) | string | -- | 署名单位原文 |
| institution_id | Private | BIGINT | long | -- | 署名单位归一结果 |

## 成果-领域（`out_output_field`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| output_id | Private | BIGINT | long | FK | -- |
| field_id | Private | BIGINT | long | FK | -- |
| is_primary | Private | TINYINT(1) | boolean | -- | -- |

## 来源引用（`out_source_ref`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| output_id | Private | BIGINT | long | FK | -- |
| source_id | Private | BIGINT | long | FK | -- |
| source_url | Private | VARCHAR(1024) | string | -- | -- |
| snapshot_ref | Private | VARCHAR(512) | string | -- | OBS 快照引用 |
| collected_at | Private | DATETIME(3) | string | -- | -- |
| is_mock | Private | TINYINT(1) | boolean | -- | 模拟数据必须可见 |

## 更新记录（`out_update_record`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| target_type | Private | VARCHAR(16) | string | -- | output/scholar/institution/field |
| target_id | Private | BIGINT | long | -- | -- |
| change_type | Private | VARCHAR(16) | string | -- | create/update/merge/delete/restore |
| change_summary | Private | JSON | object | -- | -- |
| reason | Private | VARCHAR(512) | string | -- | -- |
| source_ref_id | Private | BIGINT | long | -- | -- |
| batch_id | Private | BIGINT | long | -- | 处理批次 |
| operator_id | Private | BIGINT | long | -- | 空表示系统任务 |
| created_at | Private | DATETIME(3) | string | -- | -- |

## 数据源登记（`col_source`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| source_key | Private | VARCHAR(64) | string | -- | -- |
| name | Private | VARCHAR(128) | string | -- | -- |
| source_type | Private | VARCHAR(16) | string | -- | -- |
| access_method | Private | VARCHAR(64) | string | -- | -- |
| permission_status | Private | VARCHAR(16) | string | -- | pending/approved/rejected |
| robots_allowed | Private | TINYINT(1) | boolean | -- | -- |
| license | Private | VARCHAR(128) | string | -- | -- |
| rate_limit_qps | Private | DECIMAL(6,2) | double | -- | 单域名 QPS，硬下限见 SPEC-COLL-001 |
| mock_data_ref | Private | VARCHAR(512) | string | -- | -- |
| status | Private | VARCHAR(16) | string | -- | active/inactive/degraded |
| registered_version | Private | VARCHAR(32) | string | -- | -- |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| version | Private | INT | int | -- | -- |

## 采集任务（`col_task`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| source_id | Private | BIGINT | long | FK | -- |
| scope | Private | JSON | object | -- | 范围描述 |
| window_start | Private | DATETIME(3) | string | -- | -- |
| window_end | Private | DATETIME(3) | string | -- | -- |
| status | Private | VARCHAR(16) | string | -- | pending/running/success/failed/retrying/stopped |
| progress_done | Private | INT | int | -- | -- |
| progress_total | Private | INT | int | -- | -- |
| retry_count | Private | TINYINT | short | -- | -- |
| result_code | Private | VARCHAR(24) | string | -- | success/partial_success |
| fail_reason | Private | VARCHAR(512) | string | -- | -- |
| idempotency_key | Private | VARCHAR(64) | string | -- | -- |
| operator_id | Private | BIGINT | long | -- | -- |
| started_at | Private | DATETIME(3) | string | -- | -- |
| finished_at | Private | DATETIME(3) | string | -- | -- |
| stopped_at | Private | DATETIME(3) | string | -- | -- |
| stop_reason | Private | VARCHAR(256) | string | -- | -- |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| version | Private | INT | int | -- | -- |

## 采集分片日志（`col_task_log`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| task_id | Private | BIGINT | long | FK | -- |
| shard_id | Private | VARCHAR(64) | string | -- | -- |
| window_start | Private | DATETIME(3) | string | -- | -- |
| window_end | Private | DATETIME(3) | string | -- | -- |
| cursor_value | Private | VARCHAR(512) | string | -- | 断点游标 |
| status | Private | VARCHAR(16) | string | -- | running/success/failed/skipped |
| processed_count | Private | INT | int | -- | -- |
| failed_count | Private | INT | int | -- | -- |
| error_msg | Private | VARCHAR(512) | string | -- | -- |
| started_at | Private | DATETIME(3) | string | -- | -- |
| finished_at | Private | DATETIME(3) | string | -- | -- |

## 认领申请（`clm_claim_request`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| scholar_id | Private | BIGINT | long | FK | 目标学者档案 |
| applicant_user_id | Private | BIGINT | long | FK | 申请人账号 |
| status | Private | VARCHAR(24) | string | -- | submitted/verifying/pending_review/pending_conditions/expired/approved/rejected |
| material_refs | Private | JSON | object | -- | 证明材料引用（OBS） |
| submitted_at | Private | DATETIME(3) | string | -- | -- |
| verified_at | Private | DATETIME(3) | string | -- | -- |
| reviewed_at | Private | DATETIME(3) | string | -- | -- |
| reviewer_id | Private | BIGINT | long | -- | 审核人，禁止与申请人相同 |
| reject_reason | Private | VARCHAR(512) | string | -- | -- |
| previous_application_id | Private | BIGINT | long | -- | 驳回后新建申请的原单引用 |
| idempotency_key | Private | VARCHAR(64) | string | -- | 同一身份重复申请幂等 |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| version | Private | INT | int | -- | -- |

## 认领审核决定（`clm_claim_review`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| claim_id | Private | BIGINT | long | FK | -- |
| reviewer_id | Private | BIGINT | long | -- | -- |
| decision | Private | VARCHAR(16) | string | -- | approve/reject |
| checklist | Private | JSON | object | -- | 逐项勾选：清晰/有效/一致 |
| comment | Private | VARCHAR(512) | string | -- | -- |
| decided_at | Private | DATETIME(3) | string | -- | -- |

## 登录账号（`sys_user`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| username | Private | VARCHAR(64) | string | -- | -- |
| password_hash | Private | VARCHAR(256) | string | -- | -- |
| status | Private | VARCHAR(16) | string | -- | -- |
| created_at | Private | DATETIME(3) | string | -- | -- |
| updated_at | Private | DATETIME(3) | string | -- | -- |
| deleted | Private | TINYINT(1) | boolean | -- | -- |

## sys_role（`sys_role`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| code | Private | VARCHAR(32) | string | -- | visitor/scholar/admin |
| name | Private | VARCHAR(64) | string | -- | -- |

## sys_user_role（`sys_user_role`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| user_id | Private | BIGINT | long | FK | -- |
| role_id | Private | BIGINT | long | FK | -- |

## 审计日志（`sys_audit_log`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| operator_id | Private | BIGINT | long | -- | 系统任务为空 |
| action | Private | VARCHAR(64) | string | -- | -- |
| resource_type | Private | VARCHAR(32) | string | -- | -- |
| resource_id | Private | BIGINT | long | -- | -- |
| result | Private | VARCHAR(16) | string | -- | success/failure |
| detail | Private | JSON | object | -- | -- |
| ip | Private | VARCHAR(45) | string | -- | -- |
| created_at | Private | DATETIME(3) | string | -- | -- |

## 统计日快照（`sta_metric_daily`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| metric_code | Private | VARCHAR(48) | string | -- | 如 output_count/citation_sum |
| scope_type | Private | VARCHAR(16) | string | -- | institution/field/scholar/global |
| scope_id | Private | BIGINT | long | -- | -- |
| stat_date | Private | DATE | string | -- | -- |
| value | Private | DECIMAL(20,4) | double | -- | -- |
| metric_version | Private | VARCHAR(16) | string | -- | -- |
| generated_at | Private | DATETIME(3) | string | -- | -- |

## 事务发件箱（`sys_outbox`）

| 名称 | 别名 | 描述 | 范围 | 类型 | 初始值 | 静态 | 继承自 | 构造型 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| id | Private | BIGINT | long | PK | -- |
| aggregate_type | Private | VARCHAR(32) | string | -- | -- |
| aggregate_id | Private | BIGINT | long | -- | -- |
| event_type | Private | VARCHAR(64) | string | -- | -- |
| payload | Private | JSON | object | -- | -- |
| status | Private | VARCHAR(16) | string | -- | pending/sent/failed |
| retry_count | Private | TINYINT | short | -- | -- |
| created_at | Private | DATETIME(3) | string | -- | -- |
| sent_at | Private | DATETIME(3) | string | -- | -- |


本轮审核（2026-11-17）：审核人吕海齐（指定）；授权设计归档合并，验证及剩余事项见 TASK-component-b-review-001；实施验收记录见代码阶段测试报告。
