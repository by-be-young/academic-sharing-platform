-- C1-08 认领闭环持久化表（MySQL 8.0 / H2 兼容写法）
-- 归属：scholar-service 自有表；与 database/schema.sql 的 clm_* 命名保持一致。
-- 说明：若并入主 schema，请由数据库负责人合并本文件，避免本服务直接改总 schema。

CREATE TABLE IF NOT EXISTS clm_claim_request (
    id                     VARCHAR(64)  NOT NULL PRIMARY KEY,
    scholar_id             VARCHAR(64)  NOT NULL,
    applicant_account_id   VARCHAR(64)  NOT NULL,
    status                 VARCHAR(32)  NOT NULL,
    queue_state            VARCHAR(32)  NOT NULL,
    missing_conditions     VARCHAR(512) NOT NULL DEFAULT '',
    review_reason          VARCHAR(1024) NULL,
    version                BIGINT       NOT NULL DEFAULT 1,
    submitted_at           TIMESTAMP    NOT NULL,
    reviewed_at            TIMESTAMP    NULL,
    previous_application_id VARCHAR(64) NULL
);

CREATE INDEX IF NOT EXISTS idx_claim_account ON clm_claim_request (applicant_account_id, status);
CREATE INDEX IF NOT EXISTS idx_claim_status ON clm_claim_request (status, submitted_at);

CREATE TABLE IF NOT EXISTS clm_claim_material (
    id                VARCHAR(64)  NOT NULL PRIMARY KEY,
    claim_id          VARCHAR(64)  NULL,
    owner_account_id  VARCHAR(64)  NOT NULL,
    content_type      VARCHAR(64)  NOT NULL,
    bytes             BIGINT       NOT NULL,
    storage_ref       VARCHAR(128) NOT NULL,
    created_at        TIMESTAMP    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_material_claim ON clm_claim_material (claim_id);

CREATE TABLE IF NOT EXISTS clm_grant (
    id          VARCHAR(64) NOT NULL PRIMARY KEY,
    account_id  VARCHAR(64) NOT NULL,
    scholar_id  VARCHAR(64) NOT NULL,
    granted_at  TIMESTAMP   NOT NULL,
    CONSTRAINT uk_grant_account UNIQUE (account_id)
);

CREATE TABLE IF NOT EXISTS clm_idempotency (
    account_id  VARCHAR(64) NOT NULL,
    idem_key    VARCHAR(128) NOT NULL,
    claim_id    VARCHAR(64) NOT NULL,
    created_at  TIMESTAMP   NOT NULL,
    CONSTRAINT pk_idem PRIMARY KEY (account_id, idem_key)
);

CREATE TABLE IF NOT EXISTS clm_claim_appeal (
    id                    VARCHAR(64)  NOT NULL PRIMARY KEY,
    claim_id              VARCHAR(64)  NOT NULL,
    applicant_account_id  VARCHAR(64)  NOT NULL,
    status                VARCHAR(32)  NOT NULL,
    reason                VARCHAR(1024) NOT NULL,
    evidence_ids          VARCHAR(1024) NOT NULL DEFAULT '',
    review_reason         VARCHAR(1024) NULL,
    version               BIGINT       NOT NULL DEFAULT 1,
    submitted_at          TIMESTAMP    NOT NULL,
    reviewed_at           TIMESTAMP    NULL,
    CONSTRAINT uk_appeal_claim UNIQUE (claim_id)
);
