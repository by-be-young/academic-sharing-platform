# MySQL 字段字典

数据库设计 v2.1。36 张表，字段、索引和外键与 MySQL 8.0.45 建表结果核对；纯派生字段在「派生字段（不落库）」一节集中登记。CHECK 表达式及生成列定义见 [schema.sql](schema.sql)。

## clm_claim_material

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 认领材料标识 |
| claim_id | bigint unsigned | 是 | — | 所属申请标识，未绑定材料为空 |
| uploader_id | bigint unsigned | 否 | — | 上传账号 |
| object_key | varchar(512) | 否 | — | 受控对象存储键 |
| file_type | enum('pdf','jpg','png') | 否 | — | 材料类型 |
| byte_size | int unsigned | 否 | — | 单件字节数，上限 5,000,000 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 上传时间 UTC |
| bound_at | datetime(6) | 是 | — | 绑定到申请的时点 UTC |
| delete_after | datetime(6) | 是 | — | 清理到期时间 UTC：未绑定材料为上传后 24 小时，已绑定材料为审核结束后 90 天 |

索引：idx_material_claim（普通，claim_id）；idx_material_expiry（普通，delete_after）；PRIMARY（主键，id）；uploader_id（普通，uploader_id）。

外键：claim_id → clm_claim_request（id）。

外键：uploader_id → sys_user（id）。

## clm_claim_request

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 申请标识 |
| selected_output_ids | json | 是 | — | 身份佐证成果数组，由服务校验目标归属 |
| applicant_snapshot | json | 是 | — | 认领申请资料提交快照，服务必填；申诉沿用原申请 |
| account_id | bigint unsigned | 否 | — | 申请账号 |
| scholar_id | bigint unsigned | 否 | — | 目标学者 |
| request_kind | enum('claim','appeal') | 否 | claim | 受理类型：认领申请或申诉 |
| parent_claim_id | bigint unsigned | 是 | — | 申诉指向的原认领申请 |
| previous_application_id | bigint unsigned | 是 | — | 驳回后重提关联的旧申请 |
| status | enum('submitted','verifying','pending_conditions','pending_review','approved','rejected','expired') | 否 | — | 持久化申请状态 |
| queue_state | enum('normal','held') | 否 | normal | 审核队列状态，held 表示后到的竞争申请挂起 |
| reason | varchar(1024) | 是 | — | 申诉理由或申请补充说明 |
| missing_conditions | json | 是 | — | 待补件缺项列表 |
| submitted_at | datetime(6) | 否 | — | 提交时间 UTC |
| conditions_due_at | datetime(6) | 是 | — | 待补件截止 UTC |
| version | bigint unsigned | 否 | 1 | 并发审核版本 |

索引：account_id（普通，account_id）；idx_claim_due（普通，status、conditions_due_at）；idx_claim_kind_status（普通，request_kind、status、submitted_at）；idx_claim_queue（普通，status、submitted_at、id）；idx_claim_scholar_status（普通，scholar_id、status）；parent_claim_id（普通，parent_claim_id）；previous_application_id（普通，previous_application_id）；PRIMARY（主键，id）；uk_claim_grant_identity（唯一，id、account_id、scholar_id）；uk_claim_review_identity（唯一，id、account_id）。

外键：account_id → sys_user（id）。

外键：scholar_id → sch_scholar（id）。

外键：parent_claim_id → clm_claim_request（id）。

外键：previous_application_id → clm_claim_request（id）。

## clm_claim_review

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 审核记录标识 |
| claim_id | bigint unsigned | 否 | — | 申请标识 |
| applicant_id | bigint unsigned | 否 | — | 申请账号，和申请记录一致 |
| reviewer_id | bigint unsigned | 否 | — | 审核账号 |
| decision | enum('approved','rejected') | 否 | — | 审核决定 |
| check_clear | tinyint(1) | 否 | — | 勾选：材料清晰可核对 |
| check_valid | tinyint(1) | 否 | — | 勾选：材料在有效期内且信息一致 |
| check_consistent | tinyint(1) | 否 | — | 勾选：材料与目标学者一致 |
| reason | varchar(1024) | 否 | — | 审核依据或驳回理由 |
| reviewed_at | datetime(6) | 否 | — | 审核时间 UTC |

索引：claim_id（普通，claim_id、applicant_id）；idx_review_history（普通，claim_id、reviewed_at）；PRIMARY（主键，id）；reviewer_id（普通，reviewer_id）。

外键：claim_id,applicant_id → clm_claim_request（id,account_id）。

外键：reviewer_id → sys_user（id）。

## clm_portal_grant

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 授权标识 |
| claim_id | bigint unsigned | 否 | — | 已通过的申请标识 |
| account_id | bigint unsigned | 否 | — | 受授权账号 |
| scholar_id | bigint unsigned | 否 | — | 授权门户对应学者 |
| granted_at | datetime(6) | 否 | — | 授予时间 UTC |
| revoked_at | datetime(6) | 是 | — | 撤销时间 UTC |
| active_marker | tinyint | 是 | STORED GENERATED | 当前有效授权标记 |

索引：claim_id（普通，claim_id、account_id、scholar_id）；PRIMARY（主键，id）；uk_grant_active_account（唯一，account_id、active_marker）；uk_grant_active_scholar（唯一，scholar_id、active_marker）；uk_grant_claim（唯一，claim_id）。

外键：claim_id,account_id,scholar_id → clm_claim_request（id,account_id,scholar_id）。

## col_source

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 数据源标识 |
| name | varchar(255) | 否 | — | 公开数据源名称 |
| robots_allowed | tinyint(1) | 是 | — | 是否允许采集 |
| license | varchar(255) | 是 | — | 许可标识或登记名称 |
| rate_limit | decimal(8,4) | 是 | — | 每秒请求上限 |
| config_version | varchar(64) | 否 | — | 注册表版本，准入校验与变更留痕使用 |
| status | enum('active','inactive','degraded') | 否 | active | 数据源可用状态 |
| permission_status | enum('pending','approved','rejected') | 否 | pending | 逐源准入结论 |
| validation_reasons | json | 是 | — | 最近一次准入校验的缺项或拒绝依据列表 |
| validated_at | datetime(6) | 是 | — | 最近一次准入校验时间 UTC |

索引：PRIMARY（主键，id）。

## col_task

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 任务标识 |
| source_id | bigint unsigned | 否 | — | 任务数据源 |
| status | enum('pending','running','success','failed','retrying','stopped') | 否 | — | 任务状态，接口按契约返回大写值 |
| result_status | enum('complete','partial_success') | 是 | — | 结果分级，未形成结果为空 |
| attempt | int unsigned | 否 | 1 | 执行尝试序号，重开后递增，不改变 taskId+shardId 分片幂等 |
| operation_action | enum('stop','reopen') | 是 | — | 最近一次人工动作 |
| operation_state | enum('accepted','processing','completed') | 是 | — | 人工动作处理进度 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 提交时间 UTC |
| started_at | datetime(6) | 是 | — | 开始时间 UTC |
| finished_at | datetime(6) | 是 | — | 结束时间 UTC |
| progress_updated_at | datetime(6) | 是 | — | 最近一次进度上报时间 UTC |
| processed_count | int unsigned | 否 | 0 | 已处理数量 |
| total_count | int unsigned | 是 | — | 可用总数量，未知为空 |
| fetched_count | int unsigned | 否 | 0 | 已抓取记录数 |
| failed_count | int unsigned | 否 | 0 | 失败记录数 |
| failure_reasons | json | 是 | — | 失败原因列表，无失败时为空 |
| index_state | enum('pending','processing','ready','failed') | 否 | pending | 下游索引同步状态 |
| stats_state | enum('pending','processing','ready','failed') | 否 | pending | 下游统计刷新状态 |
| version | bigint unsigned | 否 | 1 | 并发状态更新版本 |

索引：idx_task_schedule（普通，status、created_at、id）；idx_task_source_status（普通，source_id、status）；idx_task_started（普通，started_at）；PRIMARY（主键，id）。

外键：source_id → col_source（id）。

## col_task_log

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| task_id | bigint unsigned | 否 | — | 任务标识 |
| shard_id | varchar(128) | 否 | — | 任务内分片标识 |
| status | enum('PENDING','RUNNING','SUCCESS','FAILED','RETRYING','STOPPED') | 否 | — | 分片执行状态 |
| cursor_value | text | 是 | — | 断点游标 |
| retry_count | smallint unsigned | 否 | 0 | 已重试次数 |
| last_error | varchar(1024) | 是 | — | 最近失败原因 |
| updated_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED on update CURRENT_TIMESTAMP(6) | 最近更新时间 UTC |

索引：PRIMARY（主键，task_id、shard_id）。

外键：task_id → col_task（id）。

## evt_consumed

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| consumer_code | varchar(64) | 否 | — | 消费方标识 |
| event_id | varchar(64) | 否 | — | 事件标识 |
| aggregate_version | bigint unsigned | 否 | — | 已处理对象版本 |
| completed_at | datetime(6) | 否 | — | 消费完成时间 UTC |

索引：PRIMARY（主键，consumer_code、event_id）。

## evt_outbox

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| event_id | varchar(64) | 否 | — | 事件唯一标识 |
| aggregate_type | varchar(64) | 否 | — | 对象类型 |
| aggregate_id | varchar(128) | 否 | — | 对象标识 |
| aggregate_version | bigint unsigned | 否 | — | 对象事实版本 |
| event_type | varchar(64) | 否 | — | 事件类型 |
| payload | json | 否 | — | 待发布契约载荷 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 创建时间 UTC |
| published_at | datetime(6) | 是 | — | 发布确认时间 UTC |

索引：idx_outbox_dispatch（普通，published_at、created_at）；idx_outbox_version（普通，aggregate_type、aggregate_id、aggregate_version）；PRIMARY（主键，event_id）。

## gov_governance_action

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 治理动作标识 |
| item_id | bigint unsigned | 否 | — | 治理项标识 |
| action_code | varchar(64) | 否 | — | 治理动作码 |
| idempotency_key | varchar(128) | 否 | — | 幂等键，同一键重复提交返回既有结果 |
| preview_id | varchar(64) | 是 | — | 影响预览标识 |
| preview_version | bigint unsigned | 是 | — | 预览所依据的数据版本 |
| affected_outputs | int unsigned | 是 | — | 预览受影响成果数 |
| affected_scholars | int unsigned | 是 | — | 预览受影响学者数 |
| affected_search | int unsigned | 是 | — | 预览受影响检索结果数 |
| affected_ids | json | 是 | — | 受影响对象标识列表 |
| before_value | json | 是 | — | 变更前值 |
| after_value | json | 是 | — | 变更后值 |
| result | enum('applied','rejected') | 是 | — | 执行结果，未执行为空 |
| audit_id | bigint unsigned | 是 | — | 对应审计日志标识 |
| executed_by | bigint unsigned | 是 | — | 执行操作账号 |
| executed_at | datetime(6) | 是 | — | 执行时间 UTC |
| version | bigint unsigned | 否 | 1 | 并发执行版本 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 创建时间 UTC |

索引：audit_id（普通，audit_id）；executed_by（普通，executed_by）；idx_gov_action_item（普通，item_id、created_at）；PRIMARY（主键，id）；uk_gov_action_idempotency（唯一，idempotency_key）。

外键：item_id → gov_governance_item（id）。

外键：audit_id → sys_audit_log（id）。

外键：executed_by → sys_user（id）。

## gov_governance_item

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 治理项标识 |
| kind | varchar(64) | 否 | — | 问题类型：重复、学者关联、分类等 |
| status | enum('pending','applied','rejected') | 否 | pending | 处理状态 |
| object_type | varchar(64) | 否 | — | 涉及对象类型 |
| object_id | bigint unsigned | 否 | — | 涉及对象标识 |
| evidence_ref | varchar(512) | 是 | — | 证据引用，指向来源记录或原始快照 |
| decision_note | varchar(1024) | 是 | — | 处理决定说明 |
| decided_by | bigint unsigned | 是 | — | 处理操作账号 |
| decided_at | datetime(6) | 是 | — | 处理时间 UTC |
| version | bigint unsigned | 否 | 1 | 并发处理版本 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 登记时间 UTC |

索引：decided_by（普通，decided_by）；idx_gov_item_object（普通，object_type、object_id）；idx_gov_item_status（普通，status、created_at）；PRIMARY（主键，id）。

外键：decided_by → sys_user（id）。

## out_award

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| output_id | bigint unsigned | 否 | — | 获奖成果标识 |
| output_type | enum('paper','patent','project','award') | 否 | award | 获奖类型 |
| award_name | varchar(255) | 否 | — | 奖项名称 |
| award_level | varchar(128) | 是 | — | 奖项等级 |
| institution_id | bigint unsigned | 是 | — | 获奖机构，机构单独获奖时可无个人获奖者 |

索引：institution_id（普通，institution_id）；output_id（普通，output_id、output_type）；PRIMARY（主键，output_id）。

外键：output_id,output_type → out_output（id,output_type）。

外键：institution_id → sch_institution（id）。

## out_award_output

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| award_id | bigint unsigned | 否 | — | 获奖成果标识 |
| output_id | bigint unsigned | 否 | — | 关联成果标识 |

索引：output_id（普通，output_id）；PRIMARY（主键，award_id、output_id）。

外键：award_id → out_award（output_id）。

外键：output_id → out_output（id）。

## out_award_recipient

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 获奖者记录标识 |
| award_id | bigint unsigned | 否 | — | 获奖成果标识 |
| scholar_id | bigint unsigned | 是 | — | 已匹配学者 |
| recipient_name | varchar(255) | 否 | — | 来源记载获奖者姓名 |

索引：PRIMARY（主键，id）；scholar_id（普通，scholar_id）；uk_award_recipient（唯一，award_id、scholar_id）。

外键：award_id → out_award（output_id）。

外键：scholar_id → sch_scholar（id）。

## out_correction

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 纠错受理单标识 |
| output_id | bigint unsigned | 否 | — | 被纠错成果标识 |
| submitter_id | bigint unsigned | 是 | — | 提交账号，匿名提交为空 |
| description | text | 否 | — | 问题描述 |
| source_references | json | 是 | — | 佐证来源地址列表 |
| status | enum('submitted') | 否 | submitted | 受理状态，契约当前仅 submitted，后续处理转入治理项 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 提交时间 UTC |

索引：idx_correction_output（普通，output_id、created_at）；idx_correction_status（普通，status、created_at）；PRIMARY（主键，id）；submitter_id（普通，submitter_id）。

外键：output_id → out_output（id）。

外键：submitter_id → sys_user（id）。

## out_output

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 统一成果标识 |
| output_type | enum('paper','patent','project','award') | 否 | — | 成果类型判别 |
| title | varchar(512) | 否 | — | 成果标题 |
| related_year | smallint unsigned | 是 | — | 来源年份 |
| related_month | tinyint unsigned | 是 | — | 来源提供月份时填写 |
| related_date | date | 是 | — | 仅来源精确到日时填写 |
| date_precision | enum('day','month','year','unknown') | 否 | — | 来源日期精度 |
| title_norm | varchar(512) | 是 | — | 归一标题，供去重候选比对 |
| content_hash | char(64) | 是 | — | 内容指纹，供去重与变更判定 |
| merged_into | bigint unsigned | 是 | — | 归并目标成果标识，未归并为空 |
| deleted | tinyint(1) | 否 | 0 | 逻辑删除标记 |
| is_public | tinyint(1) | 否 | 0 | 是否允许公开投影 |
| is_simulated | tinyint(1) | 否 | 0 | 模拟数据标记 |
| version | bigint unsigned | 否 | 1 | 事实版本，供乐观锁和索引投影 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 创建时间 UTC |
| updated_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED on update CURRENT_TIMESTAMP(6) | 更新时间 UTC |

索引：idx_output_content_hash（普通，content_hash）；idx_output_merged_into（普通，merged_into）；idx_output_title_norm（普通，title_norm）；idx_output_type_time（普通，output_type、related_year、related_month、related_date）；PRIMARY（主键，id）；uk_output_id_type（唯一，id、output_type）。

外键：merged_into → out_output（id）。

## out_output_author

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 署名关系标识 |
| output_id | bigint unsigned | 否 | — | 成果标识 |
| scholar_id | bigint unsigned | 否 | — | 学者标识，可为未认领档案 |
| author_order | int unsigned | 是 | — | 来源给出的正整数位次，未知为空 |
| author_role | varchar(64) | 是 | — | 来源角色，未知为空 |
| role_key | varchar(64) | 是 | STORED GENERATED | 用于统一空角色的唯一键 |

索引：idx_author_scholar（普通，scholar_id、output_id）；PRIMARY（主键，id）；uk_output_scholar_role（唯一，output_id、scholar_id、role_key）。

外键：output_id → out_output（id）。

外键：scholar_id → sch_scholar（id）。

## out_output_author_institution

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| author_id | bigint unsigned | 否 | — | 署名关系标识 |
| institution_id | bigint unsigned | 否 | — | 署名时的机构标识 |

索引：idx_signed_institution（普通，institution_id、author_id）；PRIMARY（主键，author_id、institution_id）。

外键：author_id → out_output_author（id）。

外键：institution_id → sch_institution（id）。

## out_output_field

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| output_id | bigint unsigned | 否 | — | 成果标识 |
| field_id | bigint unsigned | 否 | — | 领域节点标识 |
| taxonomy_version | varchar(32) | 否 | — | 领域分类版本 |
| is_primary | tinyint(1) | 否 | 0 | 是否主领域 |
| primary_marker | tinyint | 是 | STORED GENERATED | 同版本最多一个主领域 |

索引：idx_output_field（普通，field_id、taxonomy_version）；PRIMARY（主键，output_id、field_id）；uk_output_primary_field（唯一，output_id、taxonomy_version、primary_marker）。

外键：output_id → out_output（id）。

外键：field_id,taxonomy_version → sch_field（id,taxonomy_version）。

## out_output_source

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| output_id | bigint unsigned | 否 | — | 成果标识 |
| source_ref_id | bigint unsigned | 否 | — | 来源引用标识 |

索引：PRIMARY（主键，output_id、source_ref_id）；source_ref_id（普通，source_ref_id）。

外键：output_id → out_output（id）。

外键：source_ref_id → out_source_ref（id）。

## out_paper

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| output_id | bigint unsigned | 否 | — | 论文成果标识 |
| output_type | enum('paper','patent','project','award') | 否 | paper | 论文类型 |
| doi | varchar(255) | 是 | — | 归一 DOI |
| venue | varchar(255) | 是 | — | 期刊或会议 |
| abstract | text | 是 | — | 摘要 |
| keywords | json | 是 | — | 关键词列表 |
| citation_count | int unsigned | 是 | — | 可用引用量，未知为空 |

索引：output_id（普通，output_id、output_type）；PRIMARY（主键，output_id）；uk_output_doi（唯一，doi）。

外键：output_id,output_type → out_output（id,output_type）。

## out_patent

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| output_id | bigint unsigned | 否 | — | 专利成果标识 |
| output_type | enum('paper','patent','project','award') | 否 | patent | 专利类型 |
| patent_no | varchar(128) | 是 | — | 专利号 |
| applicants | json | 是 | — | 来源记录的申请主体，发明人通过署名关系记录 |
| application_date | date | 是 | — | 来源提供的完整申请日 |
| grant_date | date | 是 | — | 来源提供的完整授权日 |
| legal_status | varchar(64) | 是 | — | 法律状态 |

索引：idx_patent_no（普通，patent_no）；output_id（普通，output_id、output_type）；PRIMARY（主键，output_id）。

外键：output_id,output_type → out_output（id,output_type）。

## out_project

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| output_id | bigint unsigned | 否 | — | 科研项目成果标识 |
| output_type | enum('paper','patent','project','award') | 否 | project | 科研项目类型 |
| project_no | varchar(128) | 是 | — | 资助或立项编号 |
| principal_id | bigint unsigned | 否 | — | 项目负责人对应的学者 |
| institution_id | bigint unsigned | 是 | — | 依托机构 |
| category | varchar(128) | 是 | — | 项目类别 |
| starts_on | date | 是 | — | 来源提供的完整起始日 |
| ends_on | date | 是 | — | 来源提供的完整结束日 |

索引：idx_project_no（普通，project_no）；institution_id（普通，institution_id）；output_id（普通，output_id、output_type）；PRIMARY（主键，output_id）；principal_id（普通，principal_id）。

外键：output_id,output_type → out_output（id,output_type）。

外键：principal_id → sch_scholar（id）。

外键：institution_id → sch_institution（id）。

## out_source_record

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 来源记录标识 |
| source_id | bigint unsigned | 否 | — | 已登记数据源 |
| external_id | varchar(255) | 否 | — | 源内记录标识 |
| content_fingerprint | char(64) | 否 | — | 来源记录内容指纹 |
| record_version | bigint unsigned | 否 | 1 | 同一来源记录的版本序号，内容变化时递增 |
| collected_at | datetime(6) | 否 | — | 采集时间 UTC |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 入库时间 UTC |

索引：idx_source_record_collected（普通，source_id、collected_at）；idx_source_record_fingerprint（普通，content_fingerprint）；PRIMARY（主键，id）；uk_source_record_version（唯一，source_id、external_id、record_version）。

外键：source_id → col_source（id）。

## out_source_ref

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 来源引用标识 |
| source_id | bigint unsigned | 否 | — | 已登记数据源 |
| external_id | varchar(255) | 否 | — | 源内稳定标识 |
| source_url | varchar(2048) | 是 | — | 公开来源地址 |
| snapshot_key | varchar(512) | 是 | — | OBS 原始记录定位 |
| attribution | varchar(255) | 是 | — | 来源署名 |
| collected_at | datetime(6) | 否 | — | 采集时间 UTC |

索引：PRIMARY（主键，id）；uk_source_external（唯一，source_id、external_id）。

外键：source_id → col_source（id）。

## sch_field

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 版本内领域节点标识 |
| taxonomy_version | varchar(32) | 否 | — | 分类版本 |
| code | varchar(64) | 否 | — | 领域代码 |
| name | varchar(255) | 否 | — | 领域名称 |
| parent_id | bigint unsigned | 是 | — | 同版本父节点 |
| depth | tinyint unsigned | 否 | — | 层级，从一级起 |

索引：idx_field_parent（普通，parent_id、taxonomy_version）；PRIMARY（主键，id）；uk_field_id_version（唯一，id、taxonomy_version）；uk_field_version_code（唯一，taxonomy_version、code）。

外键：parent_id,taxonomy_version → sch_field（id,taxonomy_version）。

## sch_institution

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 机构标识 |
| name | varchar(255) | 否 | — | 规范名称 |
| name_norm | varchar(255) | 否 | — | 归一名称 |
| name_en | varchar(255) | 是 | — | 英文名称 |
| aliases | json | 是 | — | 可用别名列表 |
| country_code | char(2) | 是 | — | 国家或地区代码 |

索引：idx_institution_country（普通，country_code）；idx_institution_norm（普通，name_norm、country_code）；PRIMARY（主键，id）。

## sch_scholar

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 学者标识 |
| portal_visibility | json | 是 | — | 对象类别可见性；默认 public 与 authorized_only |
| display_name | varchar(255) | 否 | — | 展示姓名 |
| name_norm | varchar(255) | 否 | — | 归一姓名，用于候选匹配 |
| orcid | char(19) | 是 | — | 可用 ORCID，缺失为空 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 创建时间 UTC |
| updated_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED on update CURRENT_TIMESTAMP(6) | 最后更新时间 UTC |

索引：idx_scholar_name（普通，name_norm）；PRIMARY（主键，id）；uk_scholar_orcid（唯一，orcid）。

## sch_scholar_field

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| scholar_id | bigint unsigned | 否 | — | 学者标识 |
| field_id | bigint unsigned | 否 | — | 版本化领域节点标识 |

索引：field_id（普通，field_id）；PRIMARY（主键，scholar_id、field_id）。

外键：scholar_id → sch_scholar（id）。

外键：field_id → sch_field（id）。

## sch_scholar_institution

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| scholar_id | bigint unsigned | 否 | — | 学者标识 |
| institution_id | bigint unsigned | 否 | — | 任职机构标识 |

索引：idx_affiliation_institution（普通，institution_id、scholar_id）；PRIMARY（主键，scholar_id、institution_id）。

外键：scholar_id → sch_scholar（id）。

外键：institution_id → sch_institution（id）。

## sta_metric_daily

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 统计快照记录标识 |
| snapshot_date | date | 否 | — | 快照业务日期 |
| metric_code | varchar(64) | 否 | — | 指标编码 |
| scope_code | varchar(64) | 否 | — | 统计范围 |
| period_code | varchar(32) | 否 | — | 统计期间 |
| taxonomy_version | varchar(32) | 否 | — | 所用分类版本 |
| entity_key | varchar(128) | 否 | — | 榜单主体标识 |
| metric_value | decimal(24,6) | 否 | — | 指标值 |

索引：idx_metric_rank（普通，metric_code、scope_code、period_code、taxonomy_version、snapshot_date、metric_value、entity_key）；PRIMARY（主键，id）；uk_metric_date_scope（唯一，snapshot_date、metric_code、scope_code、period_code、taxonomy_version、entity_key）。

## sys_audit_log

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 审计日志标识 |
| trace_id | varchar(64) | 否 | — | 请求或事件追踪标识 |
| actor_type | varchar(32) | 否 | — | 操作者类型：account 或 system |
| actor_id | bigint unsigned | 是 | — | 操作账号，系统动作为空 |
| action | varchar(64) | 否 | — | 操作动作码 |
| object_type | varchar(64) | 否 | — | 被操作对象类型 |
| object_id | varchar(128) | 否 | — | 被操作对象标识 |
| detail | text | 是 | — | 操作说明，不含密钥与个人敏感信息 |
| before_value | json | 是 | — | 脱敏后的对象变更前值 |
| after_value | json | 是 | — | 脱敏后的对象变更后值 |
| result | varchar(32) | 否 | — | 处理结果码 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 操作时间 UTC |

索引：idx_audit_actor_time（普通，actor_id、created_at）；idx_audit_object_time（普通，object_type、object_id、created_at）；idx_audit_trace（普通，trace_id）；PRIMARY（主键，id）。

外键：actor_id → sys_user（id）。

## sys_role

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 角色标识 |
| code | varchar(64) | 否 | — | 角色编码 |
| name | varchar(128) | 否 | — | 角色名称 |
| builtin | tinyint(1) | 否 | 0 | 是否内置角色，内置角色不删除 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 创建时间 UTC |

索引：PRIMARY（主键，id）；uk_role_code（唯一，code）。

## sys_role_permission

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| role_id | bigint unsigned | 否 | — | 角色标识 |
| permission_code | enum('collection:manage','claim:review','data:govern','permission:configure') | 否 | — | 权限码，四类固定取值 |

索引：PRIMARY（主键，role_id、permission_code）。

外键：role_id → sys_role（id）。

## sys_user

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 账号标识 |
| username | varchar(128) | 否 | — | 登录名 |
| password_hash | varchar(255) | 否 | — | 口令散列，算法与参数由认证服务配置 |
| email | varchar(320) | 是 | — | 联系邮箱，管理员初始化账号时登记 |
| status | enum('active','disabled') | 否 | active | 账号可用状态 |
| token_version | bigint unsigned | 否 | 0 | 令牌版本，改密或停用时递增使旧令牌失效 |
| created_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 创建时间 UTC |

索引：PRIMARY（主键，id）；uk_user_email（唯一，email）；uk_user_username（唯一，username）。

## sys_user_role

| 字段 | 类型 | 可空 | 默认与属性 | 说明 |
| --- | --- | --- | --- | --- |
| id | bigint unsigned | 否 | — | 授权记录标识 |
| account_id | bigint unsigned | 否 | — | 被授权账号 |
| role_id | bigint unsigned | 否 | — | 被授予角色 |
| granted_at | datetime(6) | 否 | CURRENT_TIMESTAMP(6)，DEFAULT_GENERATED | 授予时间 UTC |
| granted_by | bigint unsigned | 是 | — | 授予操作账号，初始化时为空 |
| revoked_at | datetime(6) | 是 | — | 撤销时间 UTC |
| active_marker | tinyint | 是 | STORED GENERATED | 当前有效授权标记 |

索引：granted_by（普通，granted_by）；idx_user_role_account（普通，account_id）；PRIMARY（主键，id）；role_id（普通，role_id）；uk_user_role_active（唯一，account_id、role_id、active_marker）。

外键：account_id → sys_user（id）。

外键：role_id → sys_role（id）。

外键：granted_by → sys_user（id）。

## 派生字段（不落库）

以下响应字段由上述表列实时计算、聚合或由服务层快照提供，不单独建列；契约见 `contracts/openapi/` v1.0。完整字段→表列/派生矩阵见 [契约字段映射矩阵](契约字段映射矩阵.md)，无落点字段的处理结论见该文 §7。

| 字段 | 所属契约 | 派生方式 |
| --- | --- | --- |
| statusUrl | CollectionTask | 由任务标识拼接轮询地址 |
| eligible / reasons | SourceValidation | 由 col_source 三项登记、状态与准入结论实时判定 |
| permissions | CurrentUser | 由有效 sys_user_role 经 sys_role_permission 聚合 |
| scholarId | CurrentUser | 由有效 clm_portal_grant 反查，账号不直接持有学者标识 |
| granted | PermissionReceipt | 由 sys_user_role 是否存在有效授权判定 |
| institutionNames | ScholarCard / PortalScholar | 由 sch_scholar_institution 关联 sch_institution.name 聚合 |
| claimState | ScholarCard / PortalScholar | 由 clm_portal_grant 是否存在有效授权判定 |
| researchFields | ScholarPortal | 由 sch_scholar_field 关联 sch_field.name 聚合；不可用时为 null |
| outputCounts | ScholarPortal | 由 out_output_author 关联 out_output.output_type 分组计数 |
| panelStatus | ScholarPortal | 门户聚合缓存状态与 dataAsOf；服务层提供，不落 MySQL |
| missingItems | PortalCompleteness | 由学者字段、成果关联与来源登记规则实时比对 |
| reviewReason / reviewedAt | Claim / ClaimAppeal | 取最近一条 clm_claim_review.reason / reviewed_at |
| relatedOutputs | RelatedOutputs | 按公开标题与关键词检索 out_output，不落库 |
| sourceCount / registeredSourceCount / missingFields | SourceCompleteness | 由 out_output_source、out_source_ref 与完整性规则聚合 |
| ruleVersion | SourceCompleteness | 规则配置版本，服务层提供，不落 MySQL |
| state / snapshot.meta / dataStatus | Overview / Rankings / Network / Trends | 统计快照任务状态与元数据，服务层/缓存提供 |
| snapshot.result 聚合字段 | Overview / Rankings / Network / Trends | 由 sta_metric_daily 与成果、学者、机构事实表聚合或计算 |
| NetworkPath / NetworkCentrality / FieldForecast | 统计 | 图路径、中心度与时序预测结果，服务层计算，不落 MySQL |
| OutputSupplement | 成果补充 | 生成结果由服务层实时提供，不持久化正文；`generated=true` 标识生成产出 |

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v2.1 | 2026-11-29 | 邹恒洲 / TODO | 补申请快照与可见性列，数据源缺项可空及获批约束；表数保持 36 |

## 2026-11-29 修订记录

| 日期 | 修改人/审核人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 / TODO | 补申请快照与可见性列，数据源缺项可空及获批约束；表数保持 36 |
