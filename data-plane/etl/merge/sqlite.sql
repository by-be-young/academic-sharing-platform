-- 隔离测试夹具：只模拟 C1-04 用到的基线列，不是 MySQL 迁移。
CREATE TABLE IF NOT EXISTS col_source (
  id INTEGER PRIMARY KEY, name TEXT NOT NULL,
  robots_allowed INTEGER, license TEXT, rate_limit REAL,
  config_version TEXT NOT NULL DEFAULT '', status TEXT NOT NULL DEFAULT 'active',
  permission_status TEXT NOT NULL DEFAULT 'pending', attribution TEXT,
  validation_reasons TEXT, validated_at TEXT
);
CREATE TABLE IF NOT EXISTS sch_scholar (id INTEGER PRIMARY KEY, display_name TEXT NOT NULL, name_norm TEXT NOT NULL, orcid TEXT UNIQUE);
CREATE TABLE IF NOT EXISTS sch_institution (id INTEGER PRIMARY KEY, name TEXT, name_norm TEXT);
CREATE TABLE IF NOT EXISTS sch_scholar_institution (scholar_id INTEGER REFERENCES sch_scholar(id), institution_id INTEGER REFERENCES sch_institution(id), PRIMARY KEY(scholar_id,institution_id));
CREATE TABLE IF NOT EXISTS sch_field (id INTEGER PRIMARY KEY, code TEXT, name TEXT, taxonomy_version TEXT, depth INTEGER, parent_id INTEGER);
CREATE TABLE IF NOT EXISTS sch_scholar_field (scholar_id INTEGER REFERENCES sch_scholar(id), field_id INTEGER REFERENCES sch_field(id), PRIMARY KEY(scholar_id,field_id));
CREATE TABLE IF NOT EXISTS out_output (id INTEGER PRIMARY KEY, output_type TEXT NOT NULL CHECK(output_type IN ('paper','patent','project','award')), title TEXT NOT NULL, title_norm TEXT, related_year INTEGER, related_month INTEGER, related_date TEXT, date_precision TEXT, content_hash TEXT, merged_into INTEGER, deleted INTEGER NOT NULL DEFAULT 0, is_public INTEGER NOT NULL DEFAULT 0, is_simulated INTEGER NOT NULL DEFAULT 0, version INTEGER NOT NULL CHECK(version>0), updated_at TEXT);
CREATE TABLE IF NOT EXISTS out_paper (output_id INTEGER PRIMARY KEY REFERENCES out_output(id), doi TEXT UNIQUE, venue TEXT, abstract TEXT, keywords TEXT, citation_count INTEGER);
CREATE TABLE IF NOT EXISTS out_patent (output_id INTEGER PRIMARY KEY REFERENCES out_output(id), patent_no TEXT, applicants TEXT, application_date TEXT, grant_date TEXT, legal_status TEXT);
CREATE TABLE IF NOT EXISTS out_project (output_id INTEGER PRIMARY KEY REFERENCES out_output(id), project_no TEXT, principal_id INTEGER NOT NULL REFERENCES sch_scholar(id), institution_id INTEGER REFERENCES sch_institution(id), category TEXT, starts_on TEXT, ends_on TEXT);
CREATE TABLE IF NOT EXISTS out_award (output_id INTEGER PRIMARY KEY REFERENCES out_output(id), award_name TEXT NOT NULL, award_level TEXT, institution_id INTEGER REFERENCES sch_institution(id));
CREATE TABLE IF NOT EXISTS out_award_recipient (id INTEGER PRIMARY KEY, award_id INTEGER REFERENCES out_award(output_id), scholar_id INTEGER REFERENCES sch_scholar(id), recipient_name TEXT, UNIQUE(award_id,scholar_id));
CREATE TABLE IF NOT EXISTS out_output_author (id INTEGER PRIMARY KEY, output_id INTEGER REFERENCES out_output(id), scholar_id INTEGER REFERENCES sch_scholar(id), author_order INTEGER, author_role TEXT, role_key TEXT GENERATED ALWAYS AS (coalesce(author_role,'')) STORED, UNIQUE(output_id,scholar_id,role_key));
CREATE TABLE IF NOT EXISTS out_output_author_institution (author_id INTEGER REFERENCES out_output_author(id), institution_id INTEGER REFERENCES sch_institution(id), PRIMARY KEY(author_id,institution_id));
CREATE TABLE IF NOT EXISTS out_output_field (output_id INTEGER REFERENCES out_output(id), field_id INTEGER REFERENCES sch_field(id), taxonomy_version TEXT, is_primary INTEGER, PRIMARY KEY(output_id,field_id));
CREATE TABLE IF NOT EXISTS out_source_ref (id INTEGER PRIMARY KEY, source_id INTEGER REFERENCES col_source(id), external_id TEXT NOT NULL, source_url TEXT, snapshot_key TEXT, attribution TEXT, collected_at TEXT NOT NULL, UNIQUE(source_id,external_id));
CREATE TABLE IF NOT EXISTS out_source_record (id INTEGER PRIMARY KEY, source_id INTEGER REFERENCES col_source(id), external_id TEXT NOT NULL, content_fingerprint TEXT NOT NULL, record_version INTEGER NOT NULL, collected_at TEXT NOT NULL, UNIQUE(source_id,external_id,record_version));
CREATE TABLE IF NOT EXISTS out_output_source (output_id INTEGER REFERENCES out_output(id), source_ref_id INTEGER REFERENCES out_source_ref(id), PRIMARY KEY(output_id,source_ref_id));
CREATE TABLE IF NOT EXISTS sys_audit_log (id INTEGER PRIMARY KEY, trace_id TEXT NOT NULL, actor_type TEXT NOT NULL, actor_id INTEGER, action TEXT NOT NULL, object_type TEXT NOT NULL, object_id TEXT NOT NULL, detail TEXT, before_value TEXT, after_value TEXT, result TEXT NOT NULL, created_at TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS gov_governance_item (id INTEGER PRIMARY KEY, kind TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'pending', object_type TEXT NOT NULL, object_id INTEGER NOT NULL, evidence_ref TEXT, decision_note TEXT, decided_by INTEGER, decided_at TEXT, version INTEGER NOT NULL DEFAULT 1);
CREATE TABLE IF NOT EXISTS gov_governance_action (
 id INTEGER PRIMARY KEY, item_id INTEGER, action_code TEXT, idempotency_key TEXT UNIQUE, preview_id TEXT,
 preview_version INTEGER, affected_outputs INTEGER, affected_scholars INTEGER, affected_search INTEGER,
 affected_ids TEXT, before_value TEXT, after_value TEXT, result TEXT, audit_id INTEGER, executed_by INTEGER, executed_at TEXT
);
CREATE TABLE IF NOT EXISTS evt_outbox (event_id TEXT PRIMARY KEY, aggregate_type TEXT NOT NULL, aggregate_id TEXT NOT NULL, aggregate_version INTEGER NOT NULL, event_type TEXT NOT NULL, payload TEXT NOT NULL, created_at TEXT NOT NULL, published_at TEXT);
CREATE TABLE IF NOT EXISTS evt_consumed (consumer_code TEXT NOT NULL, event_id TEXT NOT NULL, aggregate_version INTEGER NOT NULL, completed_at TEXT NOT NULL, PRIMARY KEY(consumer_code,event_id));
-- 与读取模式对应的隔离夹具索引，避免万级语料下按对象/来源引用回查退化为全表扫描。
CREATE INDEX IF NOT EXISTS idx_audit_object_action ON sys_audit_log(object_type, object_id, action, created_at);
CREATE INDEX IF NOT EXISTS idx_output_source_ref ON out_output_source(source_ref_id, output_id);
CREATE INDEX IF NOT EXISTS fixture_audit_object ON sys_audit_log(action,object_type,object_id,created_at,id);
CREATE INDEX IF NOT EXISTS fixture_author_output ON out_output_author(output_id);