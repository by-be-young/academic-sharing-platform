-- 格物志 SCHOLARIS · 数据库 DDL（MySQL 8.0）
-- B 组构件设计阶段 · 数据库设计 · v0.1（2026-11-15）
-- 约定：InnoDB / utf8mb4 / UTC 时间用 DATETIME(3)；Flyway 版本号 V1__init_schema.sql
-- 依据：SRS v2.2 表 3-1、架构 §6.2、SPEC-COLL/ETL/PORT/SRCH/STAT、ADR-001/004

SET NAMES utf8mb4;
SET time_zone = '+00:00';

-- ============ 主数据 ============

CREATE TABLE sch_institution (
  id            BIGINT UNSIGNED NOT NULL COMMENT '雪花 ID',
  name          VARCHAR(256)    NOT NULL COMMENT '机构规范名',
  name_norm     VARCHAR(256)    NOT NULL COMMENT '归一化名（查重用）',
  name_en       VARCHAR(256)    NULL,
  aliases       JSON            NULL COMMENT '别名数组',
  country       CHAR(2)         NULL COMMENT 'ISO 3166-1 alpha-2',
  parent_id     BIGINT UNSIGNED NULL COMMENT '上级机构',
  created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted       TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  version       INT             NOT NULL DEFAULT 0 COMMENT '乐观锁',
  PRIMARY KEY (id),
  UNIQUE KEY uk_institution_norm (name_norm),
  KEY idx_country (country),
  KEY idx_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='机构';

CREATE TABLE sch_field (
  id               BIGINT UNSIGNED NOT NULL,
  code             VARCHAR(32)     NOT NULL COMMENT '领域代码',
  name             VARCHAR(128)    NOT NULL,
  parent_code      VARCHAR(32)     NULL COMMENT '父领域代码（最多三级）',
  level            TINYINT         NOT NULL DEFAULT 1,
  category_version VARCHAR(16)     NOT NULL COMMENT '分类体系版本',
  source_tag       VARCHAR(64)     NULL COMMENT '源标签映射',
  created_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted          TINYINT(1)      NOT NULL DEFAULT 0,
  version          INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_field_code (code),
  KEY idx_parent_code (parent_code),
  KEY idx_version_level (category_version, level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学术领域（分类树）';

CREATE TABLE sch_scholar (
  id             BIGINT UNSIGNED NOT NULL,
  name           VARCHAR(128)    NOT NULL COMMENT '展示名',
  name_original  VARCHAR(256)    NULL COMMENT '原文姓名',
  name_norm      VARCHAR(256)    NOT NULL COMMENT '归一化姓名',
  orcid          VARCHAR(32)     NULL,
  external_ids   JSON            NULL,
  institution_id BIGINT UNSIGNED NULL COMMENT '主机构',
  title          VARCHAR(64)     NULL COMMENT '职称',
  homepage       VARCHAR(512)    NULL,
  created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  created_by     BIGINT UNSIGNED NULL,
  deleted        TINYINT(1)      NOT NULL DEFAULT 0,
  version        INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_scholar_orcid (orcid),
  KEY idx_name_norm (name_norm),
  KEY idx_institution (institution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学者档案';

CREATE TABLE sch_scholar_field (
  scholar_id BIGINT UNSIGNED NOT NULL,
  field_id   BIGINT UNSIGNED NOT NULL,
  is_primary TINYINT(1)      NOT NULL DEFAULT 0,
  PRIMARY KEY (scholar_id, field_id),
  KEY idx_field (field_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学者-领域';

-- ============ 成果 ============

CREATE TABLE out_output (
  id                BIGINT UNSIGNED NOT NULL,
  output_type       VARCHAR(16)     NOT NULL COMMENT 'paper/patent/project/award',
  title             VARCHAR(512)    NOT NULL,
  title_norm        VARCHAR(512)    NULL COMMENT '归一化标题（不覆盖展示标题）',
  doi               VARCHAR(128)    NULL,
  publish_date      DATE            NULL COMMENT '相关日期',
  date_precision    VARCHAR(8)      NOT NULL DEFAULT 'day' COMMENT 'day/month/year/unknown',
  primary_source_id BIGINT UNSIGNED NULL COMMENT '首发数据源',
  language          CHAR(8)         NULL COMMENT 'BCP-47',
  created_at        DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at        DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  created_by        BIGINT UNSIGNED NULL,
  deleted           TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '合并后置 1，指向主记录',
  version           INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_output_doi (doi),
  KEY idx_type_publish_date (output_type, publish_date),
  KEY idx_source (primary_source_id),
  KEY idx_title_norm (title_norm)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学术成果主表（类型判别）';

CREATE TABLE out_paper (
  output_id       BIGINT UNSIGNED NOT NULL,
  venue           VARCHAR(256)    NULL COMMENT '期刊/会议',
  volume          VARCHAR(32)     NULL,
  issue           VARCHAR(32)     NULL,
  pages           VARCHAR(64)     NULL,
  abstract        TEXT            NULL,
  keywords        JSON            NULL,
  citation_count  INT             NULL COMMENT '可用引用指标',
  citation_source VARCHAR(32)     NULL,
  PRIMARY KEY (output_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='论文扩展';

CREATE TABLE out_patent (
  output_id    BIGINT UNSIGNED NOT NULL,
  patent_no    VARCHAR(64)     NULL,
  applicant    VARCHAR(256)    NULL,
  inventors    JSON            NULL,
  filing_date  DATE            NULL,
  grant_date   DATE            NULL,
  legal_status VARCHAR(32)     NULL,
  PRIMARY KEY (output_id),
  KEY idx_patent_no (patent_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='专利扩展';

CREATE TABLE out_project (
  output_id      BIGINT UNSIGNED NOT NULL,
  project_no     VARCHAR(64)     NULL,
  leader_name    VARCHAR(128)    NULL,
  institution_id BIGINT UNSIGNED NULL COMMENT '依托机构',
  category       VARCHAR(64)     NULL,
  start_date     DATE            NULL,
  end_date       DATE            NULL,
  amount         DECIMAL(18,2)   NULL COMMENT '暂不采集（保留列，源级确认后再启用）',
  PRIMARY KEY (output_id),
  KEY idx_project_no (project_no),
  KEY idx_institution (institution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='科研项目扩展';

CREATE TABLE out_award (
  output_id      BIGINT UNSIGNED NOT NULL,
  award_name     VARCHAR(256)    NULL,
  award_level    VARCHAR(64)     NULL,
  awarding_body  VARCHAR(256)    NULL,
  award_year     SMALLINT        NULL,
  institution_id BIGINT UNSIGNED NULL COMMENT '机构获奖时填写',
  PRIMARY KEY (output_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='获奖扩展';

CREATE TABLE out_output_author (
  id               BIGINT UNSIGNED NOT NULL,
  output_id        BIGINT UNSIGNED NOT NULL,
  scholar_id       BIGINT UNSIGNED NOT NULL,
  role             VARCHAR(16)     NOT NULL COMMENT 'author/inventor/leader/winner',
  author_order     SMALLINT        NULL COMMENT '仅论文有顺序',
  affiliation_raw  VARCHAR(256)    NULL COMMENT '署名单位原文',
  institution_id   BIGINT UNSIGNED NULL COMMENT '署名单位归一结果',
  PRIMARY KEY (id),
  UNIQUE KEY uk_output_scholar_role (output_id, scholar_id, role),
  KEY idx_scholar_id (scholar_id),
  KEY idx_institution (institution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='成果-学者署名关系';

CREATE TABLE out_output_field (
  output_id  BIGINT UNSIGNED NOT NULL,
  field_id   BIGINT UNSIGNED NOT NULL,
  is_primary TINYINT(1)      NOT NULL DEFAULT 0,
  PRIMARY KEY (output_id, field_id),
  KEY idx_field_id (field_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='成果-领域';

CREATE TABLE out_source_ref (
  id           BIGINT UNSIGNED NOT NULL,
  output_id    BIGINT UNSIGNED NOT NULL,
  source_id    BIGINT UNSIGNED NOT NULL,
  source_url   VARCHAR(1024)   NULL,
  snapshot_ref VARCHAR(512)    NULL COMMENT 'OBS 快照引用',
  collected_at DATETIME(3)     NOT NULL,
  is_mock      TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '模拟数据标识',
  PRIMARY KEY (id),
  KEY idx_output (output_id),
  KEY idx_source_time (source_id, collected_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='来源引用（可追溯证据）';

CREATE TABLE out_update_record (
  id             BIGINT UNSIGNED NOT NULL,
  target_type    VARCHAR(16)     NOT NULL COMMENT 'output/scholar/institution/field',
  target_id      BIGINT UNSIGNED NOT NULL,
  change_type    VARCHAR(16)     NOT NULL COMMENT 'create/update/merge/delete/restore',
  change_summary JSON            NULL,
  reason         VARCHAR(512)    NULL,
  source_ref_id  BIGINT UNSIGNED NULL,
  batch_id       BIGINT UNSIGNED NULL COMMENT '处理批次',
  operator_id    BIGINT UNSIGNED NULL COMMENT '空=系统任务',
  created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_target_time (target_type, target_id, created_at),
  KEY idx_batch (batch_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='更新记录';

-- ============ 采集 ============

CREATE TABLE col_source (
  id                 BIGINT UNSIGNED NOT NULL,
  source_key         VARCHAR(64)     NOT NULL,
  name               VARCHAR(128)    NOT NULL,
  source_type        VARCHAR(16)     NOT NULL,
  access_method      VARCHAR(64)     NULL,
  permission_status  VARCHAR(16)     NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  robots_allowed     TINYINT(1)      NULL,
  license            VARCHAR(128)    NULL,
  rate_limit_qps     DECIMAL(6,2)    NULL,
  mock_data_ref      VARCHAR(512)    NULL,
  status             VARCHAR(16)     NOT NULL DEFAULT 'inactive' COMMENT 'active/inactive/degraded',
  registered_version VARCHAR(32)     NOT NULL,
  created_at         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  version            INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_source_key (source_key),
  KEY idx_status_type (status, source_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据源登记';

CREATE TABLE col_task (
  id              BIGINT UNSIGNED NOT NULL,
  source_id       BIGINT UNSIGNED NOT NULL,
  scope           JSON            NULL,
  window_start    DATETIME(3)     NULL,
  window_end      DATETIME(3)     NULL,
  status          VARCHAR(16)     NOT NULL DEFAULT 'pending' COMMENT 'pending/running/success/failed/retrying/stopped',
  progress_done   INT             NOT NULL DEFAULT 0,
  progress_total  INT             NOT NULL DEFAULT 0,
  retry_count     TINYINT         NOT NULL DEFAULT 0,
  result_code     VARCHAR(24)     NULL COMMENT 'success/partial_success',
  fail_reason     VARCHAR(512)    NULL,
  idempotency_key VARCHAR(64)     NULL,
  operator_id     BIGINT UNSIGNED NULL,
  started_at      DATETIME(3)     NULL,
  finished_at     DATETIME(3)     NULL,
  stopped_at      DATETIME(3)     NULL,
  stop_reason     VARCHAR(256)    NULL,
  created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  version         INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_idempotency (idempotency_key),
  KEY idx_source_status (source_id, status),
  KEY idx_started_at (started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='采集任务（六态状态机）';

CREATE TABLE col_task_log (
  id              BIGINT UNSIGNED NOT NULL,
  task_id         BIGINT UNSIGNED NOT NULL,
  shard_id        VARCHAR(64)     NOT NULL,
  window_start    DATETIME(3)     NULL,
  window_end      DATETIME(3)     NULL,
  cursor_value    VARCHAR(512)    NULL COMMENT '断点游标',
  status          VARCHAR(16)     NOT NULL COMMENT 'running/success/failed/skipped',
  processed_count INT             NOT NULL DEFAULT 0,
  failed_count    INT             NOT NULL DEFAULT 0,
  error_msg       VARCHAR(512)    NULL,
  started_at      DATETIME(3)     NULL,
  finished_at     DATETIME(3)     NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_task_shard (task_id, shard_id),
  KEY idx_task_id (task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='采集分片执行日志';

-- ============ 认领 ============

CREATE TABLE clm_claim_request (
  id                       BIGINT UNSIGNED NOT NULL,
  scholar_id               BIGINT UNSIGNED NOT NULL,
  applicant_user_id        BIGINT UNSIGNED NOT NULL,
  status                   VARCHAR(24)     NOT NULL COMMENT 'submitted/verifying/pending_review/pending_conditions/expired/approved/rejected',
  material_refs            JSON            NULL,
  submitted_at             DATETIME(3)     NOT NULL,
  verified_at              DATETIME(3)     NULL,
  reviewed_at              DATETIME(3)     NULL,
  reviewer_id              BIGINT UNSIGNED NULL,
  reject_reason            VARCHAR(512)    NULL,
  previous_application_id  BIGINT UNSIGNED NULL COMMENT '驳回后新申请指向原单',
  idempotency_key          VARCHAR(64)     NULL,
  created_at               DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at               DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  version                  INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_claim_idem (idempotency_key),
  KEY idx_scholar_status (scholar_id, status),
  KEY idx_status_submitted (status, submitted_at),
  KEY idx_applicant (applicant_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='认领申请';

CREATE TABLE clm_claim_review (
  id         BIGINT UNSIGNED NOT NULL,
  claim_id   BIGINT UNSIGNED NOT NULL,
  reviewer_id BIGINT UNSIGNED NOT NULL,
  decision   VARCHAR(16)     NOT NULL COMMENT 'approve/reject',
  checklist  JSON            NULL COMMENT '清晰/有效/一致逐项勾选',
  comment    VARCHAR(512)    NULL,
  decided_at DATETIME(3)     NOT NULL,
  PRIMARY KEY (id),
  KEY idx_claim_time (claim_id, decided_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='认领审核决定';

-- ============ 账号与审计 ============

CREATE TABLE sys_user (
  id            BIGINT UNSIGNED NOT NULL,
  username      VARCHAR(64)     NOT NULL,
  password_hash VARCHAR(256)    NOT NULL,
  status        VARCHAR(16)     NOT NULL DEFAULT 'active',
  created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted       TINYINT(1)      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录账号';

CREATE TABLE sys_role (
  id   BIGINT UNSIGNED NOT NULL,
  code VARCHAR(32)     NOT NULL COMMENT 'visitor/scholar/admin',
  name VARCHAR(64)     NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_role_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色';

CREATE TABLE sys_user_role (
  user_id BIGINT UNSIGNED NOT NULL,
  role_id BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY (user_id, role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='账号-角色';

CREATE TABLE sys_audit_log (
  id            BIGINT UNSIGNED NOT NULL,
  operator_id   BIGINT UNSIGNED NULL COMMENT '系统任务为空',
  action        VARCHAR(64)     NOT NULL,
  resource_type VARCHAR(32)     NOT NULL,
  resource_id   BIGINT UNSIGNED NULL,
  result        VARCHAR(16)     NOT NULL COMMENT 'success/failure',
  detail        JSON            NULL,
  ip            VARCHAR(45)     NULL,
  created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_operator_created_at (operator_id, created_at),
  KEY idx_resource (resource_type, resource_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理操作审计';

-- ============ 统计与事件 ============

CREATE TABLE sta_metric_daily (
  id             BIGINT UNSIGNED NOT NULL,
  metric_code    VARCHAR(48)     NOT NULL,
  scope_type     VARCHAR(16)     NOT NULL COMMENT 'institution/field/scholar/global',
  scope_id       BIGINT UNSIGNED NULL,
  stat_date      DATE            NOT NULL,
  value          DECIMAL(20,4)   NOT NULL DEFAULT 0,
  metric_version VARCHAR(16)     NOT NULL,
  generated_at   DATETIME(3)     NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_metric_date_scope (metric_code, scope_type, scope_id, stat_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='统计指标日快照';

CREATE TABLE sys_outbox (
  id             BIGINT UNSIGNED NOT NULL,
  aggregate_type VARCHAR(32)     NOT NULL,
  aggregate_id   BIGINT UNSIGNED NOT NULL,
  event_type     VARCHAR(64)     NOT NULL,
  payload        JSON            NOT NULL,
  status         VARCHAR(16)     NOT NULL DEFAULT 'pending' COMMENT 'pending/sent/failed',
  retry_count    TINYINT         NOT NULL DEFAULT 0,
  created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  sent_at        DATETIME(3)     NULL,
  PRIMARY KEY (id),
  KEY idx_status_created (status, created_at),
  KEY idx_aggregate (aggregate_type, aggregate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='事务性发件箱（ADR-004）';
