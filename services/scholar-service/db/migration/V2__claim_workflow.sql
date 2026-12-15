-- 在公共 V1 基线之上追加认领服务自有结构。
CREATE TABLE clm_account_guard (
  account_id BIGINT UNSIGNED PRIMARY KEY COMMENT '锁定提交与资格授予的账号键'
) ENGINE=InnoDB COMMENT='认领写操作的账号并发锁';

CREATE TABLE clm_idempotency (
  scope_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY COMMENT '主体、操作及幂等键的摘要',
  payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '规范化载荷摘要',
  http_status SMALLINT UNSIGNED NOT NULL COMMENT '首次响应状态',
  location VARCHAR(128) NULL COMMENT '首次响应相对路径',
  response_data TEXT NOT NULL COMMENT '首次响应的加密业务数据',
  expires_at DATETIME(6) NOT NULL COMMENT '成功提交后 24 小时',
  KEY idx_clm_idempotency_expiry (expires_at)
) ENGINE=InnoDB COMMENT='与认领写操作同一事务完成的幂等记录';

ALTER TABLE clm_claim_material
  ADD COLUMN removed BOOLEAN NOT NULL DEFAULT FALSE COMMENT '从最终材料列表移除，保留原归属至清理',
  ADD KEY idx_clm_material_object_key (object_key);
