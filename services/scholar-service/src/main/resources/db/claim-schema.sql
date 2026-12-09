-- C1-08 认领闭环：与 docs/05-构件设计/database/schema.sql 对齐
-- 说明：本文件不复述全部 DDL，仅供 scholar-service 独立启动使用；
--       正式结构以 database/schema.sql 为准，合并由数据库负责人执行。

CREATE TABLE IF NOT EXISTS clm_claim_request (
  id BIGINT PRIMARY KEY,
  account_id BIGINT NOT NULL,
  scholar_id BIGINT NOT NULL,
  request_kind VARCHAR(8) NOT NULL DEFAULT 'claim',
  parent_claim_id BIGINT NULL,
  previous_application_id BIGINT NULL,
  applicant_snapshot VARCHAR(2048) NULL,
  selected_output_ids VARCHAR(1024) NULL,
  status VARCHAR(32) NOT NULL,
  queue_state VARCHAR(8) NOT NULL DEFAULT 'normal',
  reason VARCHAR(1024) NULL,
  missing_conditions VARCHAR(512) NULL,
  submitted_at TIMESTAMP NOT NULL,
  conditions_due_at TIMESTAMP NULL,
  version BIGINT NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_claim_scholar_status ON clm_claim_request (scholar_id, status);
CREATE INDEX IF NOT EXISTS idx_claim_queue ON clm_claim_request (status, submitted_at, id);
CREATE INDEX IF NOT EXISTS idx_claim_kind_status ON clm_claim_request (request_kind, status, submitted_at);

CREATE TABLE IF NOT EXISTS clm_claim_material (
  id BIGINT PRIMARY KEY,
  claim_id BIGINT NULL,
  uploader_id BIGINT NOT NULL,
  object_key VARCHAR(512) NOT NULL,
  file_type VARCHAR(8) NOT NULL,
  byte_size BIGINT NOT NULL,
  created_at TIMESTAMP NOT NULL,
  bound_at TIMESTAMP NULL,
  delete_after TIMESTAMP NULL
);
CREATE INDEX IF NOT EXISTS idx_material_claim ON clm_claim_material (claim_id);

CREATE TABLE IF NOT EXISTS clm_claim_review (
  id BIGINT PRIMARY KEY,
  claim_id BIGINT NOT NULL,
  applicant_id BIGINT NOT NULL,
  reviewer_id BIGINT NOT NULL,
  decision VARCHAR(16) NOT NULL,
  check_clear BOOLEAN NOT NULL,
  check_valid BOOLEAN NOT NULL,
  check_consistent BOOLEAN NOT NULL,
  reason VARCHAR(1024) NOT NULL,
  reviewed_at TIMESTAMP NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_review_history ON clm_claim_review (claim_id, reviewed_at);

CREATE TABLE IF NOT EXISTS clm_portal_grant (
  id BIGINT PRIMARY KEY,
  claim_id BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  scholar_id BIGINT NOT NULL,
  granted_at TIMESTAMP NOT NULL,
  revoked_at TIMESTAMP NULL,
  active_marker INT GENERATED ALWAYS AS (CASE WHEN revoked_at IS NULL THEN 1 ELSE NULL END),
  CONSTRAINT uk_grant_active_account UNIQUE (account_id, active_marker)
);

-- 辅助表：提交幂等键。schema.sql 暂无此表，是否并入待数据库负责人确认。
CREATE TABLE IF NOT EXISTS clm_idempotency (
  account_id BIGINT NOT NULL,
  idem_key VARCHAR(128) NOT NULL,
  claim_id BIGINT NOT NULL,
  created_at TIMESTAMP NOT NULL,
  PRIMARY KEY (account_id, idem_key)
);
