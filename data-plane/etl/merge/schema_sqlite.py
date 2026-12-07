"""本地事务测试用 SQLite Schema；与 MySQL 基线的差异见 C1-04 GAP 记录。"""

from __future__ import annotations

import sqlite3

_DDL_STATEMENTS = """
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS col_source (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL,
  robots_allowed INTEGER NULL,
  license TEXT NULL,
  rate_limit REAL NULL,
  config_version TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'active',
  permission_status TEXT NOT NULL DEFAULT 'approved'
);

CREATE TABLE IF NOT EXISTS sch_scholar (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  display_name TEXT NOT NULL,
  name_norm TEXT NOT NULL,
  orcid TEXT NULL UNIQUE,
  claimed INTEGER NOT NULL DEFAULT 0,
  origin TEXT NOT NULL DEFAULT 'collected',
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sch_institution (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  name_norm TEXT NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS sch_field (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  taxonomy_version TEXT NOT NULL,
  code TEXT NOT NULL,
  name TEXT NOT NULL,
  UNIQUE (taxonomy_version, code)
);

CREATE TABLE IF NOT EXISTS out_output (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  output_type TEXT NOT NULL CHECK (output_type IN ('paper','patent','project','award')),
  title TEXT NOT NULL,
  related_year INTEGER NULL,
  related_month INTEGER NULL,
  related_date TEXT NULL,
  date_precision TEXT NOT NULL CHECK (date_precision IN ('day','month','year','unknown')),
  title_norm TEXT NULL,
  content_hash TEXT NULL,
  merged_into INTEGER NULL REFERENCES out_output(id),
  deleted INTEGER NOT NULL DEFAULT 0,
  is_public INTEGER NOT NULL DEFAULT 1,
  is_simulated INTEGER NOT NULL DEFAULT 0,
  version INTEGER NOT NULL DEFAULT 1,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  CHECK (merged_into IS NULL OR merged_into <> id),
  CHECK (
    (date_precision = 'unknown' AND related_year IS NULL AND related_month IS NULL AND related_date IS NULL)
    OR (date_precision = 'year' AND related_year IS NOT NULL AND related_month IS NULL AND related_date IS NULL)
    OR (date_precision = 'month' AND related_year IS NOT NULL AND related_month IS NOT NULL AND related_date IS NULL)
    OR (date_precision = 'day' AND related_date IS NOT NULL AND related_year IS NOT NULL AND related_month IS NOT NULL)
  )
);

CREATE TABLE IF NOT EXISTS out_paper (
  output_id INTEGER PRIMARY KEY REFERENCES out_output(id),
  output_type TEXT NOT NULL DEFAULT 'paper' CHECK (output_type = 'paper'),
  doi TEXT NULL UNIQUE,
  venue TEXT NULL,
  volume TEXT NULL,
  issue TEXT NULL,
  pages TEXT NULL,
  abstract TEXT NULL,
  keywords TEXT NULL,
  citation_count INTEGER NULL
);

CREATE TABLE IF NOT EXISTS out_patent (
  output_id INTEGER PRIMARY KEY REFERENCES out_output(id),
  output_type TEXT NOT NULL DEFAULT 'patent' CHECK (output_type = 'patent'),
  patent_no TEXT NULL,
  patent_type TEXT NULL,
  applicants TEXT NULL,
  application_date TEXT NULL,
  grant_date TEXT NULL,
  legal_status TEXT NULL
);

CREATE TABLE IF NOT EXISTS out_project (
  output_id INTEGER PRIMARY KEY REFERENCES out_output(id),
  output_type TEXT NOT NULL DEFAULT 'project' CHECK (output_type = 'project'),
  project_no TEXT NULL,
  principal_id INTEGER NULL REFERENCES sch_scholar(id),
  institution_id INTEGER NULL REFERENCES sch_institution(id),
  category TEXT NULL,
  output_status TEXT NULL,
  starts_on TEXT NULL,
  ends_on TEXT NULL
);

CREATE TABLE IF NOT EXISTS out_award (
  output_id INTEGER PRIMARY KEY REFERENCES out_output(id),
  output_type TEXT NOT NULL DEFAULT 'award' CHECK (output_type = 'award'),
  award_name TEXT NOT NULL,
  award_level TEXT NULL,
  awarding_body TEXT NULL,
  institution_id INTEGER NULL REFERENCES sch_institution(id)
);

CREATE TABLE IF NOT EXISTS out_output_author (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  output_id INTEGER NOT NULL REFERENCES out_output(id),
  scholar_id INTEGER NOT NULL REFERENCES sch_scholar(id),
  author_order INTEGER NULL CHECK (author_order IS NULL OR author_order > 0),
  author_role TEXT NULL,
  role_key TEXT NOT NULL DEFAULT '',
  UNIQUE (output_id, scholar_id, role_key)
);

CREATE TABLE IF NOT EXISTS out_output_author_institution (
  author_id INTEGER NOT NULL REFERENCES out_output_author(id),
  institution_id INTEGER NOT NULL REFERENCES sch_institution(id),
  PRIMARY KEY (author_id, institution_id)
);

CREATE TABLE IF NOT EXISTS out_output_field (
  output_id INTEGER NOT NULL REFERENCES out_output(id),
  field_id INTEGER NOT NULL REFERENCES sch_field(id),
  taxonomy_version TEXT NOT NULL,
  is_primary INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (output_id, field_id)
);

CREATE TABLE IF NOT EXISTS out_source_ref (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  source_id INTEGER NOT NULL REFERENCES col_source(id),
  external_id TEXT NOT NULL,
  source_url TEXT NULL,
  snapshot_key TEXT NULL,
  attribution TEXT NULL,
  collected_at TEXT NOT NULL,
  UNIQUE (source_id, external_id)
);

CREATE TABLE IF NOT EXISTS out_source_record (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  source_id INTEGER NOT NULL REFERENCES col_source(id),
  external_id TEXT NOT NULL,
  content_fingerprint TEXT NOT NULL,
  fingerprint_version TEXT NOT NULL DEFAULT 'v1',
  record_version INTEGER NOT NULL DEFAULT 1 CHECK (record_version >= 1),
  output_id INTEGER NULL REFERENCES out_output(id),
  collected_at TEXT NOT NULL,
  created_at TEXT NOT NULL,
  UNIQUE (source_id, external_id, record_version)
);

CREATE TABLE IF NOT EXISTS out_output_source (
  output_id INTEGER NOT NULL REFERENCES out_output(id),
  source_ref_id INTEGER NOT NULL REFERENCES out_source_ref(id),
  PRIMARY KEY (output_id, source_ref_id)
);

CREATE TABLE IF NOT EXISTS gov_governance_item (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  kind TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','applied','rejected')),
  object_type TEXT NOT NULL,
  object_id INTEGER NOT NULL,
  evidence_ref TEXT NULL,
  decision_note TEXT NULL,
  version INTEGER NOT NULL DEFAULT 1,
  created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_audit_log (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  trace_id TEXT NOT NULL,
  actor_type TEXT NOT NULL,
  actor_id INTEGER NULL,
  action TEXT NOT NULL,
  object_type TEXT NOT NULL,
  object_id TEXT NOT NULL,
  detail TEXT NULL,
  before_value TEXT NULL,
  after_value TEXT NULL,
  result TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS evt_outbox (
  event_id TEXT PRIMARY KEY,
  aggregate_type TEXT NOT NULL,
  aggregate_id TEXT NOT NULL,
  aggregate_version INTEGER NOT NULL,
  event_type TEXT NOT NULL,
  payload TEXT NOT NULL,
  created_at TEXT NOT NULL,
  published_at TEXT NULL
);

CREATE TABLE IF NOT EXISTS evt_consumed (
  consumer_code TEXT NOT NULL,
  event_id TEXT NOT NULL,
  aggregate_version INTEGER NOT NULL,
  completed_at TEXT NOT NULL,
  PRIMARY KEY (consumer_code, event_id)
);

CREATE TABLE IF NOT EXISTS etl_shard_idempotency (
  task_id TEXT NOT NULL,
  shard_id TEXT NOT NULL,
  attempt INTEGER NOT NULL,
  trace_id TEXT NOT NULL,
  committed_at TEXT NOT NULL,
  PRIMARY KEY (task_id, shard_id)
);

CREATE TABLE IF NOT EXISTS etl_merge_history (
  merge_id TEXT PRIMARY KEY,
  output_id INTEGER NOT NULL REFERENCES out_output(id),
  before_snapshot TEXT NULL,
  after_snapshot TEXT NOT NULL,
  rolled_back INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL
);
"""


def init_sqlite_schema(conn: sqlite3.Connection) -> None:
    """在 SQLite 连接上初始化与 V1__baseline.sql 对齐的 ETL 目标表。"""
    conn.executescript(_DDL_STATEMENTS)
    conn.row_factory = sqlite3.Row
