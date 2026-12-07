-- 只加载到新建的隔离课程样本库，包含公开、受限、删除和归并对象。
SET NAMES utf8mb4;
SET time_zone = '+00:00';

INSERT INTO sys_user (id,username,password_hash) VALUES
  (7,'fixture-owner-private','fixture-inactive-hash'),
  (8,'fixture-other','fixture-inactive-hash'),
  (9,'fixture-owner-public','fixture-inactive-hash');
INSERT INTO sch_scholar (id,display_name,name_norm,portal_visibility,orcid,created_at,updated_at) VALUES
  (1,'张示例','张示例',NULL,'0000-0001-2345-678X','2026-12-01 00:00:00','2026-12-06 01:00:00.000001'),
  (2,'受限学者','受限学者',JSON_OBJECT('portalInformation','restricted','claimEvidence','authorized_only'),NULL,
   '2026-12-01 00:00:00','2026-12-06 01:00:00.000002'),
  (3,'李示例','李示例',NULL,NULL,'2026-12-01 00:00:00','2026-12-06 01:00:00.000003'),
  (4,'公开空门户','公开空门户',NULL,NULL,'2026-12-01 00:00:00','2026-12-06 01:00:00.000004');
INSERT INTO sch_institution (id,name,name_norm) VALUES
  (11,'示例大学','示例大学'),(12,'示例研究所','示例研究所'),(13,'依托机构','依托机构');
INSERT INTO sch_scholar_institution (scholar_id,institution_id) VALUES (1,11),(1,12);
INSERT INTO sch_field (id,taxonomy_version,code,name,depth) VALUES (15,'fixture','0812','计算机科学与技术',1);
INSERT INTO sch_scholar_field (scholar_id,field_id) VALUES (1,15);

INSERT INTO clm_claim_request (id,account_id,scholar_id,status,submitted_at,selected_output_ids) VALUES
  (21,7,2,'approved','2026-12-01 01:00:00',NULL),
  (22,9,1,'approved','2026-12-01 01:00:00',JSON_ARRAY('101','105','106'));
INSERT INTO clm_portal_grant (id,claim_id,account_id,scholar_id,granted_at) VALUES
  (31,21,7,2,'2026-12-02 01:00:00'),(32,22,9,1,'2026-12-02 01:00:00');

INSERT INTO col_source (id,name,robots_allowed,license,rate_limit,config_version,permission_status) VALUES
  (51,'示例公开目录',TRUE,'CC BY 4.0',1.0000,'fixture','approved'),
  (52,'缺许可的登记源',NULL,NULL,NULL,'fixture','pending');

INSERT INTO out_output
  (id,output_type,title,related_year,related_month,related_date,date_precision,is_public,version,is_simulated) VALUES
  (101,'paper','数据治理与数字馆藏',2024,NULL,NULL,'year',TRUE,4,TRUE),
  (102,'patent','数据溯源方法',2025,2,NULL,'month',TRUE,2,TRUE),
  (103,'project','机构档案研究',NULL,NULL,NULL,'unknown',TRUE,1,TRUE),
  (104,'award','示例科技奖',2026,NULL,NULL,'year',TRUE,3,TRUE),
  (105,'paper','数字研究与治理',2023,NULL,NULL,'year',TRUE,1,TRUE),
  (106,'paper','私有论文不可返回',2023,NULL,NULL,'year',FALSE,1,TRUE),
  (107,'paper','已删论文不可返回',2023,NULL,NULL,'year',TRUE,1,TRUE),
  (108,'paper','归并论文不可返回',2023,NULL,NULL,'year',TRUE,1,TRUE);
UPDATE out_output SET deleted=1 WHERE id=107;
UPDATE out_output SET merged_into=101 WHERE id=108;
UPDATE out_output SET updated_at='2026-12-06 03:00:00';
INSERT INTO out_paper (output_id,doi,venue,abstract,keywords,citation_count) VALUES
  (101,'10.1234/demo','示例期刊','样本摘要',JSON_ARRAY('数据治理','数字馆藏'),7),
  (105,NULL,NULL,NULL,JSON_ARRAY('数据治理'),NULL),
  (106,NULL,NULL,NULL,JSON_ARRAY('数据治理'),9),
  (107,NULL,NULL,NULL,JSON_ARRAY('数据治理'),9),
  (108,NULL,NULL,NULL,JSON_ARRAY('数据治理'),9);
INSERT INTO out_patent (output_id,patent_no,applicants,application_date,legal_status) VALUES
  (102,'CN-DEMO-01',JSON_ARRAY('示例大学'),'2025-02-14','有效');
INSERT INTO out_project (output_id,project_no,principal_id,institution_id,category,starts_on) VALUES
  (103,'PROJECT-DEMO-01',3,13,'样本项目','2024-03-01');
INSERT INTO out_award (output_id,award_name,award_level,institution_id) VALUES (104,'示例科技奖','一等奖',13);
INSERT INTO out_award_recipient (id,award_id,scholar_id,recipient_name) VALUES (71,104,1,'张示例'),(72,104,NULL,'李示例');
INSERT INTO out_award_output (award_id,output_id) VALUES (104,101),(104,106);
INSERT INTO out_output_author (id,output_id,scholar_id,author_order,author_role) VALUES
  (201,101,1,1,'作者'),(202,101,3,2,'作者'),(203,102,1,1,'发明人'),(204,103,1,NULL,'参与者'),
  (205,104,1,1,'获奖人'),(206,105,3,1,'作者'),(207,106,2,1,'作者'),(208,107,1,1,'作者'),(209,108,1,1,'作者');
INSERT INTO out_output_author_institution (author_id,institution_id) VALUES (201,11),(201,12),(202,12);
INSERT INTO out_output_field (output_id,field_id,taxonomy_version,is_primary) VALUES (101,15,'fixture',TRUE);
INSERT INTO out_source_ref (id,source_id,external_id,source_url,snapshot_key,attribution,collected_at) VALUES
  (61,51,'item-101','https://example.org/paper/101','private-fixture-key','示例目录','2026-12-03 00:00:00'),
  (62,52,'item-102',NULL,NULL,NULL,'2026-12-04 00:00:00'),
  (63,51,'item-106','https://example.org/private/106',NULL,NULL,'2026-12-05 00:00:00'),
  (64,51,'item-102-raw','obs://fixture/path',NULL,'示例目录','2026-12-05 00:00:00');
INSERT INTO out_output_source (output_id,source_ref_id) VALUES (101,61),(101,62),(106,63),(102,64);
