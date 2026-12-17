-- C2-05 契约字段补齐。先执行全库 V1 和 scholar-service V2，再执行本迁移。
-- 姓名快照独立于学者署名关系，维护姓名字段不会授予门户或成果维护权限。
ALTER TABLE out_output ADD COLUMN abstract_text TEXT NULL COMMENT '非论文成果的维护摘要';
ALTER TABLE out_output ADD COLUMN keywords JSON NULL COMMENT '非论文成果的维护关键词';

ALTER TABLE out_patent ADD COLUMN inventor_names JSON NULL COMMENT '维护提交的发明人姓名，NULL 沿用历史署名投影';
ALTER TABLE out_patent ADD COLUMN grant_date_value VARCHAR(10) NULL COMMENT '契约授权日期原始精度值';
ALTER TABLE out_patent ADD COLUMN grant_date_precision ENUM('day','month','year','unknown') NULL COMMENT 'NULL 沿用历史完整授权日';

ALTER TABLE out_project MODIFY COLUMN principal_id BIGINT UNSIGNED NULL COMMENT '历史已匹配项目负责人';
ALTER TABLE out_project ADD COLUMN principal_name VARCHAR(255) NULL COMMENT '维护提交的负责人姓名';

ALTER TABLE out_award ADD COLUMN award_year SMALLINT UNSIGNED NULL COMMENT '维护提交的获奖年份';
ALTER TABLE out_award ADD COLUMN award_year_set BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否提交过独立年份，历史记录沿用成果日期';
ALTER TABLE out_award ADD CONSTRAINT chk_award_year CHECK (award_year IS NULL OR award_year BETWEEN 1 AND 9999);

ALTER TABLE out_award_recipient
  ADD COLUMN recipient_order INT UNSIGNED NULL COMMENT '维护提交的获奖者排列顺序';
