-- 格物志构件设计基线。执行前选择一个空的 MySQL 8.0.16+ 数据库。
SET NAMES utf8mb4;
SET time_zone = '+00:00';

CREATE TABLE sys_user (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '账号标识',
  username VARCHAR(128) NOT NULL UNIQUE COMMENT '登录名'
) ENGINE=InnoDB COMMENT='登录账号最小引用表';

CREATE TABLE sch_scholar (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '学者标识',
  display_name VARCHAR(255) NOT NULL COMMENT '展示姓名',
  name_norm VARCHAR(255) NOT NULL COMMENT '归一姓名，用于候选匹配',
  orcid CHAR(19) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '可用 ORCID，缺失为空',
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间 UTC',
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最后更新时间 UTC',
  UNIQUE KEY uk_scholar_orcid (orcid),
  KEY idx_scholar_name (name_norm)
) ENGINE=InnoDB COMMENT='学者档案';

CREATE TABLE sch_institution (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '机构标识',
  name VARCHAR(255) NOT NULL COMMENT '规范名称',
  name_norm VARCHAR(255) NOT NULL COMMENT '归一名称',
  name_en VARCHAR(255) NULL COMMENT '英文名称',
  aliases JSON NULL COMMENT '可用别名列表',
  country_code CHAR(2) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '国家或地区代码',
  KEY idx_institution_norm (name_norm, country_code),
  KEY idx_institution_country (country_code)
) ENGINE=InnoDB COMMENT='机构事实，同名机构由归一流程判定';

CREATE TABLE sch_scholar_institution (
  scholar_id BIGINT UNSIGNED NOT NULL COMMENT '学者标识',
  institution_id BIGINT UNSIGNED NOT NULL COMMENT '任职机构标识',
  PRIMARY KEY (scholar_id, institution_id),
  KEY idx_affiliation_institution (institution_id, scholar_id),
  FOREIGN KEY (scholar_id) REFERENCES sch_scholar (id),
  FOREIGN KEY (institution_id) REFERENCES sch_institution (id)
) ENGINE=InnoDB COMMENT='学者当前机构关联';

CREATE TABLE sch_field (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '版本内领域节点标识',
  taxonomy_version VARCHAR(32) NOT NULL COMMENT '分类版本',
  code VARCHAR(64) NOT NULL COMMENT '领域代码',
  name VARCHAR(255) NOT NULL COMMENT '领域名称',
  parent_id BIGINT UNSIGNED NULL COMMENT '同版本父节点',
  depth TINYINT UNSIGNED NOT NULL COMMENT '层级，从一级起',
  UNIQUE KEY uk_field_version_code (taxonomy_version, code),
  UNIQUE KEY uk_field_id_version (id, taxonomy_version),
  KEY idx_field_parent (parent_id, taxonomy_version),
  FOREIGN KEY (parent_id, taxonomy_version) REFERENCES sch_field (id, taxonomy_version),
  CHECK ((depth = 1 AND parent_id IS NULL) OR (depth BETWEEN 2 AND 3 AND parent_id IS NOT NULL)),
  CHECK (parent_id IS NULL OR parent_id <> id)
) ENGINE=InnoDB COMMENT='版本化领域分类树';

CREATE TABLE sch_scholar_field (
  scholar_id BIGINT UNSIGNED NOT NULL COMMENT '学者标识',
  field_id BIGINT UNSIGNED NOT NULL COMMENT '版本化领域节点标识',
  PRIMARY KEY (scholar_id, field_id),
  FOREIGN KEY (scholar_id) REFERENCES sch_scholar (id),
  FOREIGN KEY (field_id) REFERENCES sch_field (id)
) ENGINE=InnoDB COMMENT='学者研究领域';

CREATE TABLE col_source (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '数据源标识',
  name VARCHAR(255) NOT NULL COMMENT '公开数据源名称',
  robots_allowed BOOLEAN NOT NULL COMMENT '是否允许采集',
  license VARCHAR(255) NOT NULL COMMENT '许可标识或登记名称',
  rate_limit DECIMAL(8,4) NOT NULL COMMENT '每秒请求上限',
  CHECK (rate_limit > 0 AND rate_limit <= 1)
) ENGINE=InnoDB COMMENT='采集数据源准入登记';

CREATE TABLE out_output (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '统一成果标识',
  output_type ENUM('paper','patent','project','award') NOT NULL COMMENT '成果类型判别',
  title VARCHAR(512) NOT NULL COMMENT '成果标题',
  related_year SMALLINT UNSIGNED NULL COMMENT '来源年份',
  related_month TINYINT UNSIGNED NULL COMMENT '来源提供月份时填写',
  related_date DATE NULL COMMENT '仅来源精确到日时填写',
  date_precision ENUM('day','month','year','unknown') NOT NULL COMMENT '来源日期精度',
  is_public BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否允许公开投影',
  is_simulated BOOLEAN NOT NULL DEFAULT FALSE COMMENT '模拟数据标记',
  version BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '事实版本，供乐观锁和索引投影',
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间 UTC',
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '更新时间 UTC',
  UNIQUE KEY uk_output_id_type (id, output_type),
  KEY idx_output_type_time (output_type, related_year, related_month, related_date),
  CHECK (related_year IS NULL OR related_year BETWEEN 1 AND 9999),
  CHECK (related_month IS NULL OR related_month BETWEEN 1 AND 12),
  CHECK (
    (date_precision = 'unknown' AND related_year IS NULL AND related_month IS NULL AND related_date IS NULL)
    OR (date_precision = 'year' AND related_year IS NOT NULL AND related_month IS NULL AND related_date IS NULL)
    OR (date_precision = 'month' AND related_year IS NOT NULL AND related_month IS NOT NULL AND related_date IS NULL)
    OR (date_precision = 'day' AND related_date IS NOT NULL AND related_year IS NOT NULL
        AND related_month IS NOT NULL AND related_year = YEAR(related_date) AND related_month = MONTH(related_date))
  )
) ENGINE=InnoDB COMMENT='成果公共信息';

CREATE TABLE out_paper (
  output_id BIGINT UNSIGNED PRIMARY KEY COMMENT '论文成果标识',
  output_type ENUM('paper','patent','project','award') NOT NULL DEFAULT 'paper' COMMENT '论文类型',
  doi VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '归一 DOI',
  venue VARCHAR(255) NULL COMMENT '期刊或会议',
  abstract TEXT NULL COMMENT '摘要',
  keywords JSON NULL COMMENT '关键词列表',
  citation_count INT UNSIGNED NULL COMMENT '可用引用量，未知为空',
  UNIQUE KEY uk_output_doi (doi),
  FOREIGN KEY (output_id, output_type) REFERENCES out_output (id, output_type),
  CHECK (output_type = 'paper')
) ENGINE=InnoDB COMMENT='论文扩展';

CREATE TABLE out_patent (
  output_id BIGINT UNSIGNED PRIMARY KEY COMMENT '专利成果标识',
  output_type ENUM('paper','patent','project','award') NOT NULL DEFAULT 'patent' COMMENT '专利类型',
  patent_no VARCHAR(128) NULL COMMENT '专利号',
  applicants JSON NULL COMMENT '来源记录的申请主体，发明人通过署名关系记录',
  application_date DATE NULL COMMENT '来源提供的完整申请日',
  grant_date DATE NULL COMMENT '来源提供的完整授权日',
  legal_status VARCHAR(64) NULL COMMENT '法律状态',
  KEY idx_patent_no (patent_no),
  FOREIGN KEY (output_id, output_type) REFERENCES out_output (id, output_type),
  CHECK (output_type = 'patent')
) ENGINE=InnoDB COMMENT='专利扩展';

CREATE TABLE out_project (
  output_id BIGINT UNSIGNED PRIMARY KEY COMMENT '科研项目成果标识',
  output_type ENUM('paper','patent','project','award') NOT NULL DEFAULT 'project' COMMENT '科研项目类型',
  project_no VARCHAR(128) NULL COMMENT '资助或立项编号',
  principal_id BIGINT UNSIGNED NOT NULL COMMENT '项目负责人对应的学者',
  institution_id BIGINT UNSIGNED NULL COMMENT '依托机构',
  category VARCHAR(128) NULL COMMENT '项目类别',
  starts_on DATE NULL COMMENT '来源提供的完整起始日',
  ends_on DATE NULL COMMENT '来源提供的完整结束日',
  KEY idx_project_no (project_no),
  FOREIGN KEY (output_id, output_type) REFERENCES out_output (id, output_type),
  FOREIGN KEY (principal_id) REFERENCES sch_scholar (id),
  FOREIGN KEY (institution_id) REFERENCES sch_institution (id),
  CHECK (starts_on IS NULL OR ends_on IS NULL OR ends_on >= starts_on)
) ENGINE=InnoDB COMMENT='科研项目扩展';

CREATE TABLE out_award (
  output_id BIGINT UNSIGNED PRIMARY KEY COMMENT '获奖成果标识',
  output_type ENUM('paper','patent','project','award') NOT NULL DEFAULT 'award' COMMENT '获奖类型',
  award_name VARCHAR(255) NOT NULL COMMENT '奖项名称',
  award_level VARCHAR(128) NULL COMMENT '奖项等级',
  institution_id BIGINT UNSIGNED NULL COMMENT '获奖机构，机构单独获奖时可无个人获奖者',
  FOREIGN KEY (output_id, output_type) REFERENCES out_output (id, output_type),
  FOREIGN KEY (institution_id) REFERENCES sch_institution (id),
  CHECK (output_type = 'award')
) ENGINE=InnoDB COMMENT='获奖扩展，年份取成果公共日期';

CREATE TABLE out_award_recipient (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '获奖者记录标识',
  award_id BIGINT UNSIGNED NOT NULL COMMENT '获奖成果标识',
  scholar_id BIGINT UNSIGNED NULL COMMENT '已匹配学者',
  recipient_name VARCHAR(255) NOT NULL COMMENT '来源记载获奖者姓名',
  UNIQUE KEY uk_award_recipient (award_id, scholar_id),
  FOREIGN KEY (award_id) REFERENCES out_award (output_id),
  FOREIGN KEY (scholar_id) REFERENCES sch_scholar (id)
) ENGINE=InnoDB COMMENT='多人获奖逐人记录';

CREATE TABLE out_award_output (
  award_id BIGINT UNSIGNED NOT NULL COMMENT '获奖成果标识',
  output_id BIGINT UNSIGNED NOT NULL COMMENT '关联成果标识',
  PRIMARY KEY (award_id, output_id),
  FOREIGN KEY (award_id) REFERENCES out_award (output_id),
  FOREIGN KEY (output_id) REFERENCES out_output (id),
  CHECK (award_id <> output_id)
) ENGINE=InnoDB COMMENT='获奖与关联成果';

CREATE TABLE out_output_author (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '署名关系标识',
  output_id BIGINT UNSIGNED NOT NULL COMMENT '成果标识',
  scholar_id BIGINT UNSIGNED NOT NULL COMMENT '学者标识，可为未认领档案',
  author_order INT UNSIGNED NULL COMMENT '来源给出的正整数位次，未知为空',
  author_role VARCHAR(64) NULL COMMENT '来源角色，未知为空',
  role_key VARCHAR(64) GENERATED ALWAYS AS (COALESCE(author_role, '')) STORED COMMENT '用于统一空角色的唯一键',
  UNIQUE KEY uk_output_scholar_role (output_id, scholar_id, role_key),
  KEY idx_author_scholar (scholar_id, output_id),
  FOREIGN KEY (output_id) REFERENCES out_output (id),
  FOREIGN KEY (scholar_id) REFERENCES sch_scholar (id),
  CHECK (author_order IS NULL OR author_order > 0)
) ENGINE=InnoDB COMMENT='成果署名关系';

CREATE TABLE out_output_author_institution (
  author_id BIGINT UNSIGNED NOT NULL COMMENT '署名关系标识',
  institution_id BIGINT UNSIGNED NOT NULL COMMENT '署名时的机构标识',
  PRIMARY KEY (author_id, institution_id),
  KEY idx_signed_institution (institution_id, author_id),
  FOREIGN KEY (author_id) REFERENCES out_output_author (id),
  FOREIGN KEY (institution_id) REFERENCES sch_institution (id)
) ENGINE=InnoDB COMMENT='每条署名可关联零到多家机构';

CREATE TABLE out_output_field (
  output_id BIGINT UNSIGNED NOT NULL COMMENT '成果标识',
  field_id BIGINT UNSIGNED NOT NULL COMMENT '领域节点标识',
  taxonomy_version VARCHAR(32) NOT NULL COMMENT '领域分类版本',
  is_primary BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否主领域',
  primary_marker TINYINT GENERATED ALWAYS AS (IF(is_primary, 1, NULL)) STORED COMMENT '同版本最多一个主领域',
  PRIMARY KEY (output_id, field_id),
  UNIQUE KEY uk_output_primary_field (output_id, taxonomy_version, primary_marker),
  KEY idx_output_field (field_id, taxonomy_version),
  FOREIGN KEY (output_id) REFERENCES out_output (id),
  FOREIGN KEY (field_id, taxonomy_version) REFERENCES sch_field (id, taxonomy_version)
) ENGINE=InnoDB COMMENT='成果多领域标签，未分类由投影标记';

CREATE TABLE out_source_ref (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '来源引用标识',
  source_id BIGINT UNSIGNED NOT NULL COMMENT '已登记数据源',
  external_id VARCHAR(255) COLLATE utf8mb4_bin NOT NULL COMMENT '源内稳定标识',
  source_url VARCHAR(2048) NULL COMMENT '公开来源地址',
  snapshot_key VARCHAR(512) NULL COMMENT 'OBS 原始记录定位',
  attribution VARCHAR(255) NULL COMMENT '来源署名',
  collected_at DATETIME(6) NOT NULL COMMENT '采集时间 UTC',
  UNIQUE KEY uk_source_external (source_id, external_id),
  FOREIGN KEY (source_id) REFERENCES col_source (id)
) ENGINE=InnoDB COMMENT='可复用的来源证据';

CREATE TABLE out_output_source (
  output_id BIGINT UNSIGNED NOT NULL COMMENT '成果标识',
  source_ref_id BIGINT UNSIGNED NOT NULL COMMENT '来源引用标识',
  PRIMARY KEY (output_id, source_ref_id),
  FOREIGN KEY (output_id) REFERENCES out_output (id),
  FOREIGN KEY (source_ref_id) REFERENCES out_source_ref (id)
) ENGINE=InnoDB COMMENT='成果与来源关联，证据独立保留';

CREATE TABLE clm_claim_request (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '申请标识',
  account_id BIGINT UNSIGNED NOT NULL COMMENT '申请账号',
  scholar_id BIGINT UNSIGNED NOT NULL COMMENT '目标学者',
  previous_application_id BIGINT UNSIGNED NULL COMMENT '驳回后重提关联的旧申请',
  status ENUM('submitted','verifying','pending_conditions','pending_review','approved','rejected','expired') NOT NULL COMMENT '持久化申请状态',
  submitted_at DATETIME(6) NOT NULL COMMENT '提交时间 UTC',
  conditions_due_at DATETIME(6) NULL COMMENT '待补件截止 UTC',
  version BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '并发审核版本',
  UNIQUE KEY uk_claim_review_identity (id, account_id),
  UNIQUE KEY uk_claim_grant_identity (id, account_id, scholar_id),
  KEY idx_claim_scholar_status (scholar_id, status),
  KEY idx_claim_queue (status, submitted_at, id),
  KEY idx_claim_due (status, conditions_due_at),
  FOREIGN KEY (account_id) REFERENCES sys_user (id),
  FOREIGN KEY (scholar_id) REFERENCES sch_scholar (id),
  FOREIGN KEY (previous_application_id) REFERENCES clm_claim_request (id),
  CHECK (previous_application_id IS NULL OR previous_application_id <> id),
  CHECK (status <> 'pending_conditions' OR conditions_due_at IS NOT NULL)
) ENGINE=InnoDB COMMENT='门户认领申请及审核队列';

CREATE TABLE clm_claim_material (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '认领材料标识',
  claim_id BIGINT UNSIGNED NOT NULL COMMENT '申请标识',
  object_key VARCHAR(512) NOT NULL COMMENT '受控对象存储键',
  file_type ENUM('pdf','jpg','png') NOT NULL COMMENT '材料类型',
  byte_size INT UNSIGNED NOT NULL COMMENT '单件字节数',
  delete_after DATETIME(6) NULL COMMENT '审核结束后设置保留到期时间 UTC',
  KEY idx_material_expiry (delete_after),
  FOREIGN KEY (claim_id) REFERENCES clm_claim_request (id),
  CHECK (byte_size BETWEEN 1 AND 5242880)
) ENGINE=InnoDB COMMENT='认领材料元数据';

CREATE TABLE clm_claim_review (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '审核记录标识',
  claim_id BIGINT UNSIGNED NOT NULL COMMENT '申请标识',
  applicant_id BIGINT UNSIGNED NOT NULL COMMENT '申请账号，和申请记录一致',
  reviewer_id BIGINT UNSIGNED NOT NULL COMMENT '审核账号',
  decision ENUM('approved','rejected') NOT NULL COMMENT '审核决定',
  reason VARCHAR(1024) NOT NULL COMMENT '审核依据或驳回理由',
  reviewed_at DATETIME(6) NOT NULL COMMENT '审核时间 UTC',
  KEY idx_review_history (claim_id, reviewed_at),
  FOREIGN KEY (claim_id, applicant_id) REFERENCES clm_claim_request (id, account_id),
  FOREIGN KEY (reviewer_id) REFERENCES sys_user (id),
  CHECK (applicant_id <> reviewer_id)
) ENGINE=InnoDB COMMENT='认领审核轨迹';

CREATE TABLE clm_portal_grant (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '授权标识',
  claim_id BIGINT UNSIGNED NOT NULL COMMENT '已通过的申请标识',
  account_id BIGINT UNSIGNED NOT NULL COMMENT '受授权账号',
  scholar_id BIGINT UNSIGNED NOT NULL COMMENT '授权门户对应学者',
  granted_at DATETIME(6) NOT NULL COMMENT '授予时间 UTC',
  revoked_at DATETIME(6) NULL COMMENT '撤销时间 UTC',
  active_marker TINYINT GENERATED ALWAYS AS (IF(revoked_at IS NULL, 1, NULL)) STORED COMMENT '当前有效授权标记',
  UNIQUE KEY uk_grant_claim (claim_id),
  UNIQUE KEY uk_grant_active_account (account_id, active_marker),
  UNIQUE KEY uk_grant_active_scholar (scholar_id, active_marker),
  FOREIGN KEY (claim_id, account_id, scholar_id) REFERENCES clm_claim_request (id, account_id, scholar_id),
  CHECK (revoked_at IS NULL OR revoked_at >= granted_at)
) ENGINE=InnoDB COMMENT='门户管理授权与撤销历史';

CREATE TABLE col_task (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '任务标识',
  source_id BIGINT UNSIGNED NOT NULL COMMENT '任务数据源',
  status ENUM('PENDING','RUNNING','SUCCESS','FAILED','RETRYING','STOPPED','PARTIAL_SUCCESS') NOT NULL COMMENT '任务状态',
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '提交时间 UTC',
  started_at DATETIME(6) NULL COMMENT '开始时间 UTC',
  finished_at DATETIME(6) NULL COMMENT '结束时间 UTC',
  processed_count INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已处理数量',
  total_count INT UNSIGNED NULL COMMENT '可用总数量',
  version BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '并发状态更新版本',
  KEY idx_task_source_status (source_id, status),
  KEY idx_task_schedule (status, created_at, id),
  KEY idx_task_started (started_at),
  FOREIGN KEY (source_id) REFERENCES col_source (id)
) ENGINE=InnoDB COMMENT='采集任务及调度状态';

CREATE TABLE col_task_log (
  task_id BIGINT UNSIGNED NOT NULL COMMENT '任务标识',
  shard_id VARCHAR(128) COLLATE utf8mb4_bin NOT NULL COMMENT '任务内分片标识',
  status ENUM('PENDING','RUNNING','SUCCESS','FAILED','RETRYING','STOPPED') NOT NULL COMMENT '分片执行状态',
  cursor_value TEXT NULL COMMENT '断点游标',
  retry_count SMALLINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已重试次数',
  last_error VARCHAR(1024) NULL COMMENT '最近失败原因',
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近更新时间 UTC',
  PRIMARY KEY (task_id, shard_id),
  FOREIGN KEY (task_id) REFERENCES col_task (id)
) ENGINE=InnoDB COMMENT='采集分片执行记录';

CREATE TABLE sys_audit_log (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '审计日志标识',
  operator_id BIGINT UNSIGNED NOT NULL COMMENT '管理操作人',
  action_code VARCHAR(64) NOT NULL COMMENT '操作类型',
  resource_type VARCHAR(64) NOT NULL COMMENT '被操作对象类型',
  resource_id VARCHAR(128) NOT NULL COMMENT '被操作对象标识',
  result_code VARCHAR(64) NOT NULL COMMENT '处理结果',
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '操作时间 UTC',
  KEY idx_audit_operator_time (operator_id, created_at),
  KEY idx_audit_resource_time (resource_type, resource_id, created_at),
  FOREIGN KEY (operator_id) REFERENCES sys_user (id)
) ENGINE=InnoDB COMMENT='管理操作审计日志';

CREATE TABLE evt_outbox (
  event_id VARCHAR(64) PRIMARY KEY COMMENT '事件唯一标识',
  aggregate_type VARCHAR(64) NOT NULL COMMENT '对象类型',
  aggregate_id VARCHAR(128) NOT NULL COMMENT '对象标识',
  aggregate_version BIGINT UNSIGNED NOT NULL COMMENT '对象事实版本',
  event_type VARCHAR(64) NOT NULL COMMENT '事件类型',
  payload JSON NOT NULL COMMENT '待发布契约载荷',
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间 UTC',
  published_at DATETIME(6) NULL COMMENT '发布确认时间 UTC',
  KEY idx_outbox_dispatch (published_at, created_at),
  KEY idx_outbox_version (aggregate_type, aggregate_id, aggregate_version)
) ENGINE=InnoDB COMMENT='业务事实同事务写入的发件箱表型';

CREATE TABLE evt_consumed (
  consumer_code VARCHAR(64) NOT NULL COMMENT '消费方标识',
  event_id VARCHAR(64) NOT NULL COMMENT '事件标识',
  aggregate_version BIGINT UNSIGNED NOT NULL COMMENT '已处理对象版本',
  completed_at DATETIME(6) NOT NULL COMMENT '消费完成时间 UTC',
  PRIMARY KEY (consumer_code, event_id)
) ENGINE=InnoDB COMMENT='可持久查询的消费结果';

CREATE TABLE sta_metric_daily (
  id BIGINT UNSIGNED PRIMARY KEY COMMENT '统计快照记录标识',
  snapshot_date DATE NOT NULL COMMENT '快照业务日期',
  metric_code VARCHAR(64) NOT NULL COMMENT '指标编码',
  scope_code VARCHAR(64) NOT NULL COMMENT '统计范围',
  period_code VARCHAR(32) NOT NULL COMMENT '统计期间',
  taxonomy_version VARCHAR(32) NOT NULL COMMENT '所用分类版本',
  entity_key VARCHAR(128) NOT NULL COMMENT '榜单主体标识',
  metric_value DECIMAL(24,6) NOT NULL COMMENT '指标值',
  UNIQUE KEY uk_metric_date_scope (snapshot_date, metric_code, scope_code, period_code, taxonomy_version, entity_key),
  KEY idx_metric_rank (metric_code, scope_code, period_code, taxonomy_version, snapshot_date, metric_value, entity_key)
) ENGINE=InnoDB COMMENT='统计快照与排行榜重建来源';
