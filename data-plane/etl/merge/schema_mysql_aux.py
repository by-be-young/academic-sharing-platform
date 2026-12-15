"""隔离测试库辅助 DDL（仅 C1-10 集成验收使用，禁止进入正式迁移）。

冻结基线 V1__baseline.sql 不含以下表：
- etl_shard_idempotency / etl_merge_history：writer.py 的分片幂等与可回滚合并快照；
- etl_scholar_ext / etl_source_record_ext：MySQL 兼容包装层的旁路列
  （sch_scholar.claimed/origin、out_source_record.fingerprint_version/output_id）；
- adm_task_idempotency：admin-service 创建任务的 Idempotency-Key 持久化。

列语义与 etl/merge/schema_sqlite.py 对齐，类型按 MySQL 8 基线风格映射。
"""

from __future__ import annotations

AUX_DDL = [
    """
    CREATE TABLE IF NOT EXISTS etl_shard_idempotency (
      task_id VARCHAR(64) NOT NULL,
      shard_id VARCHAR(128) NOT NULL,
      attempt INT UNSIGNED NOT NULL,
      trace_id VARCHAR(64) NOT NULL,
      committed_at DATETIME(6) NOT NULL,
      PRIMARY KEY (task_id, shard_id)
    ) ENGINE=InnoDB COMMENT='C1-10 隔离库辅助：ETL 分片幂等'
    """,
    """
    CREATE TABLE IF NOT EXISTS etl_merge_history (
      merge_id VARCHAR(64) PRIMARY KEY,
      output_id BIGINT UNSIGNED NOT NULL,
      before_snapshot JSON NULL,
      after_snapshot JSON NOT NULL,
      rolled_back TINYINT(1) NOT NULL DEFAULT 0,
      created_at DATETIME(6) NOT NULL,
      KEY idx_merge_output (output_id)
    ) ENGINE=InnoDB COMMENT='C1-10 隔离库辅助：可回滚合并快照'
    """,
    """
    CREATE TABLE IF NOT EXISTS etl_scholar_ext (
      scholar_id BIGINT UNSIGNED PRIMARY KEY,
      claimed TINYINT(1) NOT NULL DEFAULT 0,
      origin VARCHAR(32) NOT NULL DEFAULT 'collected'
    ) ENGINE=InnoDB COMMENT='C1-10 隔离库辅助：学者认领状态旁路列'
    """,
    """
    CREATE TABLE IF NOT EXISTS etl_source_record_ext (
      source_id BIGINT UNSIGNED NOT NULL,
      external_id VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
      record_version BIGINT UNSIGNED NOT NULL,
      fingerprint_version VARCHAR(32) NULL,
      output_id BIGINT UNSIGNED NULL,
      PRIMARY KEY (source_id, external_id, record_version)
    ) ENGINE=InnoDB COMMENT='C1-10 隔离库辅助：来源记录指纹版本与成果关联旁路列'
    """,
    """
    CREATE TABLE IF NOT EXISTS adm_task_idempotency (
      idem_key VARCHAR(128) PRIMARY KEY,
      task_id BIGINT UNSIGNED NOT NULL,
      created_at DATETIME(6) NOT NULL
    ) ENGINE=InnoDB COMMENT='C1-10 隔离库辅助：采集任务创建幂等键'
    """,
]

# 采集数据源种子（col_source 基线无种子数据；准入合规字段满足基线 CHECK）
SOURCE_SEED = [
    """
    INSERT IGNORE INTO col_source
      (id, name, robots_allowed, license, rate_limit, config_version, status, permission_status)
    VALUES
      (910001, 'openalex', 1, 'CC0', 0.5, 'v1', 'active', 'approved'),
      (910002, 'dblp', 1, 'ODC-BY', 0.5, 'v1', 'active', 'approved')
    """,
]


def apply_aux_schema(conn) -> None:
    """在隔离库连接上执行辅助 DDL 与数据源种子（幂等）。"""
    cur = conn.cursor()
    for stmt in AUX_DDL + SOURCE_SEED:
        cur.execute(stmt)
    conn.commit()
    cur.close()