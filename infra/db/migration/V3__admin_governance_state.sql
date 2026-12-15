-- 管理服务的关系库快照存储。整份治理状态存一行，写入依赖行锁串行化。
CREATE TABLE IF NOT EXISTS adm_governance_state (
  state_key VARCHAR(64) PRIMARY KEY COMMENT '状态键，固定 governance',
  payload LONGTEXT NOT NULL COMMENT 'AdminState 的 JSON 快照',
  version BIGINT NOT NULL DEFAULT 0 COMMENT '写入次数，用于观测与排障',
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '最近写入时间 UTC'
) ENGINE=InnoDB COMMENT='管理服务治理状态快照';