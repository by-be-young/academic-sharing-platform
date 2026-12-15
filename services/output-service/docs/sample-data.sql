-- C1-06 四类成果与门户读接口的最小样本数据（幂等：先删同段标识再插入）
-- 适用范围：本地 infra/compose 的 asp 库；标识统一取 900xxx 段，避免与真实数据冲突。
USE asp;

DELETE FROM out_output_source WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_output_author_institution WHERE author_id BETWEEN 909001 AND 909099;
DELETE FROM out_output_author WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_output_field WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_source_ref WHERE id BETWEEN 900401 AND 900499;
DELETE FROM out_award_recipient WHERE award_id BETWEEN 900001 AND 900099;
DELETE FROM out_patent WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_project WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_award WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_paper WHERE output_id BETWEEN 900001 AND 900099;
DELETE FROM out_output WHERE id BETWEEN 900001 AND 900099;
DELETE FROM clm_portal_grant WHERE id BETWEEN 900601 AND 900699;
DELETE FROM clm_claim_request WHERE id BETWEEN 900501 AND 900599;
DELETE FROM sch_scholar_field WHERE scholar_id BETWEEN 900001 AND 900099;
DELETE FROM sch_scholar_institution WHERE scholar_id BETWEEN 900001 AND 900099;
DELETE FROM sch_scholar WHERE id BETWEEN 900001 AND 900099;
DELETE FROM sch_field WHERE id BETWEEN 900201 AND 900299;
DELETE FROM sch_institution WHERE id BETWEEN 900101 AND 900199;
DELETE FROM col_source WHERE id BETWEEN 900301 AND 900399;
DELETE FROM sys_user WHERE id BETWEEN 900001 AND 900099;

INSERT INTO sys_user (id, username, password_hash, status, token_version)
VALUES (900001, 'c1_06_sample', 'not-a-real-hash', 'active', 1);

INSERT INTO sch_institution (id, name, name_norm, country_code) VALUES
  (900101, '示例大学', 'shili-daxue', 'CN'),
  (900102, '示例研究院', 'shili-yanjiuyuan', 'CN');

INSERT INTO sch_scholar (id, display_name, name_norm) VALUES
  (900001, '林一', 'lin-yi'),
  (900002, '赵二', 'zhao-er');

INSERT INTO sch_scholar_institution (scholar_id, institution_id) VALUES
  (900001, 900101),
  (900002, 900102);

INSERT INTO sch_field (id, taxonomy_version, code, name, parent_id, depth) VALUES
  (900201, 'GB/T-2023', '0812', '计算机科学与技术', NULL, 1),
  (900202, 'GB/T-2023', '0805', '材料科学与工程', NULL, 1);

INSERT INTO sch_scholar_field (scholar_id, field_id) VALUES
  (900001, 900201),
  (900002, 900202);

INSERT INTO col_source (id, name, robots_allowed, license, rate_limit, config_version,
                        status, permission_status, validated_at) VALUES
  (900301, '示例开放数据库', TRUE, 'CC-BY-4.0', 0.5, 'v1', 'active', 'approved', UTC_TIMESTAMP(6)),
  (900302, '示例待审来源', FALSE, NULL, 0.5, 'v1', 'active', 'pending', NULL);

-- 门户认领：一条已通过申请与一条有效授权，使 900001 呈现 claimed
INSERT INTO clm_claim_request (id, account_id, scholar_id, request_kind, status, queue_state,
                               submitted_at, version)
VALUES (900501, 900001, 900001, 'claim', 'approved', 'normal', UTC_TIMESTAMP(6), 1);

INSERT INTO clm_portal_grant (id, claim_id, account_id, scholar_id, granted_at)
VALUES (900601, 900501, 900001, 900001, UTC_TIMESTAMP(6));

-- 成果：论文、专利、项目、获奖，外加一条非公开论文用于对象权限验证
INSERT INTO out_output (id, output_type, title, related_year, related_month, related_date,
                        date_precision, is_public, version) VALUES
  (900001, 'paper', '学术成果平台的数据治理方法研究', 2024, NULL, NULL, 'year', 1, 3),
  (900002, 'patent', '一种学术成果来源追溯装置', 2023, NULL, NULL, 'year', 1, 1),
  (900003, 'project', '学术成果知识图谱构建', 2025, 3, NULL, 'month', 1, 1),
  (900004, 'award', '示例科技进步奖', 2022, NULL, NULL, 'year', 1, 1),
  (900005, 'paper', '未公开的维护草稿', 2024, NULL, NULL, 'year', 0, 1);

INSERT INTO out_paper (output_id, doi, venue, abstract, keywords, citation_count) VALUES
  (900001, '10.0000/example.2024.001', '示例学报',
   '提出一套面向学术成果的可追溯治理方法。', JSON_ARRAY('数据治理', '学术画像'), 12),
  (900005, NULL, NULL, NULL, NULL, NULL);

INSERT INTO out_patent (output_id, patent_no, applicants, application_date, grant_date, legal_status) VALUES
  (900002, 'CN900000001A', JSON_ARRAY('示例大学'), '2023-04-11', '2024-01-09', 'granted');

INSERT INTO out_project (output_id, project_no, principal_id, institution_id, category, starts_on, ends_on) VALUES
  (900003, 'NSFC-900001', 900001, 900101, '面上项目', '2025-03-01', '2028-02-28');

INSERT INTO out_award (output_id, award_name, award_level, institution_id) VALUES
  (900004, '示例科技进步奖', '省部级一等奖', 900102);

INSERT INTO out_award_recipient (id, award_id, scholar_id, recipient_name) VALUES
  (909101, 900004, 900001, '林一'),
  (909102, 900004, NULL, '周样例');

-- 署名：论文两位作者，其中第二位来自另一机构
INSERT INTO out_output_author (id, output_id, scholar_id, author_order, author_role) VALUES
  (909001, 900001, 900001, 1, NULL),
  (909002, 900001, 900002, 2, NULL),
  (909003, 900002, 900001, 1, 'inventor'),
  (909004, 900003, 900001, 1, 'leader'),
  (909005, 900004, 900001, 1, 'winner'),
  (909006, 900005, 900001, 1, NULL);

INSERT INTO out_output_author_institution (author_id, institution_id) VALUES
  (909001, 900101),
  (909002, 900102),
  (909003, 900101),
  (909004, 900101),
  (909005, 900101),
  (909006, 900101);

INSERT INTO out_output_field (output_id, field_id, taxonomy_version, is_primary) VALUES
  (900001, 900201, 'GB/T-2023', TRUE),
  (900002, 900201, 'GB/T-2023', TRUE),
  (900003, 900201, 'GB/T-2023', TRUE),
  (900004, 900202, 'GB/T-2023', TRUE),
  (900005, 900201, 'GB/T-2023', TRUE);

-- 来源：一条已准入、一条待审；论文挂两条来源
INSERT INTO out_source_ref (id, source_id, external_id, source_url, snapshot_key, attribution, collected_at) VALUES
  (900401, 900301, 'sample-ext-001', 'https://example.org/outputs/900001', 'snapshots/900401.json', '示例开放数据库', '2026-11-12 02:00:00'),
  (900402, 900302, 'sample-ext-002', 'https://example.net/outputs/900001', NULL, '示例待审来源', '2026-11-13 03:00:00');

INSERT INTO out_output_source (output_id, source_ref_id) VALUES
  (900001, 900401),
  (900001, 900402),
  (900002, 900401),
  (900003, 900401),
  (900004, 900402),
  (900005, 900402);
