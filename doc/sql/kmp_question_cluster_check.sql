-- 问题簇检测章节依赖的库表变更
-- 数据库：kmp（MySQL 8）
-- 说明：执行前先确认列不存在；若已有同义列，请跳过对应语句并调整实体 @TableField 映射。

ALTER TABLE kmp_knowledge_query_log
    ADD COLUMN rewirtten_query      VARCHAR(500) NULL COMMENT '改写后的问题' AFTER request_id,
    ADD COLUMN cluster_check_status TINYINT      NOT NULL DEFAULT 0 COMMENT '问题簇检测状态：0-待检测 1-已完成 2-已跳过' AFTER answer_type,
    ADD COLUMN question_cluster_id  BIGINT       NULL COMMENT '检测后关联或创建的问题簇ID' AFTER cluster_check_status,
    ADD INDEX idx_cluster_check (cluster_check_status, request_start_time);

-- kmp_knowledge_question_cluster.recent_questions 由问题簇详情功能使用，建表脚本中已存在，此处无需新增。
