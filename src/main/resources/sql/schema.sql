-- 文件分析系统数据库结构设计
-- 创建数据库
CREATE DATABASE IF NOT EXISTS file_analysis CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE file_analysis;

-- 1. 文件上传记录表
CREATE TABLE file_upload_records (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    upload_id VARCHAR(64) UNIQUE NOT NULL COMMENT '上传唯一ID',
    file_name VARCHAR(255) NOT NULL COMMENT '原始文件名',
    file_size BIGINT NOT NULL COMMENT '文件大小(字节)',
    file_type VARCHAR(50) NOT NULL COMMENT '文件类型(xlsx/xls)',
    s3_bucket VARCHAR(100) NOT NULL COMMENT 'S3存储桶名称',
    s3_key VARCHAR(500) NOT NULL COMMENT 'S3存储键',
    upload_status ENUM('UPLOADING', 'COMPLETED', 'FAILED', 'CANCELLED') NOT NULL DEFAULT 'UPLOADING' COMMENT '上传状态',
    total_chunks INT DEFAULT 0 COMMENT '总分片数',
    completed_chunks INT DEFAULT 0 COMMENT '已完成分片数',
    upload_progress DECIMAL(5,2) DEFAULT 0.00 COMMENT '上传进度百分比',
    upload_start_time TIMESTAMP NULL COMMENT '上传开始时间',
    upload_end_time TIMESTAMP NULL COMMENT '上传完成时间',
    error_message TEXT COMMENT '错误信息',
    uploaded_by VARCHAR(100) COMMENT '上传用户',
    ip_address VARCHAR(45) COMMENT '上传IP地址',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    
    INDEX idx_upload_id (upload_id),
    INDEX idx_upload_status (upload_status),
    INDEX idx_created_time (created_time),
    INDEX idx_file_type (file_type),
    INDEX idx_uploaded_by (uploaded_by)
) COMMENT='文件上传记录表';

-- 2. 任务进度表
CREATE TABLE task_progress (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    task_id VARCHAR(64) UNIQUE NOT NULL COMMENT '任务唯一ID',
    parent_task_id VARCHAR(64) COMMENT '父任务ID（子任务时使用）',
    file_upload_id BIGINT NOT NULL COMMENT '关联的文件上传ID',
    task_type ENUM('FILE_PARSING', 'DATA_PROCESSING', 'RULE_EXECUTION', 'DATA_STORAGE') NOT NULL COMMENT '任务类型',
    task_status ENUM('PENDING', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED', 'RETRY') NOT NULL DEFAULT 'PENDING' COMMENT '任务状态',
    priority INT DEFAULT 0 COMMENT '任务优先级',
    total_records BIGINT DEFAULT 0 COMMENT '总记录数',
    processed_records BIGINT DEFAULT 0 COMMENT '已处理记录数',
    success_records BIGINT DEFAULT 0 COMMENT '成功记录数',
    failed_records BIGINT DEFAULT 0 COMMENT '失败记录数',
    skipped_records BIGINT DEFAULT 0 COMMENT '跳过记录数',
    progress_percentage DECIMAL(5,2) DEFAULT 0.00 COMMENT '进度百分比',
    processing_rate DECIMAL(10,2) COMMENT '处理速率(记录/秒)',
    estimated_remaining_time INT COMMENT '预计剩余时间(秒)',
    retry_count INT DEFAULT 0 COMMENT '重试次数',
    max_retry_count INT DEFAULT 3 COMMENT '最大重试次数',
    error_message TEXT COMMENT '错误信息',
    error_stack_trace TEXT COMMENT '错误堆栈信息',
    task_config JSON COMMENT '任务配置信息',
    execution_node VARCHAR(100) COMMENT '执行节点',
    started_time TIMESTAMP NULL COMMENT '任务开始时间',
    completed_time TIMESTAMP NULL COMMENT '任务完成时间',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    
    FOREIGN KEY (file_upload_id) REFERENCES file_upload_records(id) ON DELETE CASCADE,
    INDEX idx_task_id (task_id),
    INDEX idx_parent_task_id (parent_task_id),
    INDEX idx_file_upload_id (file_upload_id),
    INDEX idx_task_status (task_status),
    INDEX idx_task_type (task_type),
    INDEX idx_execution_node (execution_node),
    INDEX idx_created_time (created_time),
    INDEX idx_priority_status (priority, task_status)
) COMMENT='任务进度跟踪表';

-- 3. 数据处理结果表
CREATE TABLE data_processing_results (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    task_id VARCHAR(64) NOT NULL COMMENT '任务ID',
    business_id VARCHAR(128) NOT NULL COMMENT '业务唯一ID',
    row_number BIGINT COMMENT 'Excel行号',
    source_data JSON NOT NULL COMMENT '原始数据(JSON格式)',
    processed_data JSON COMMENT '处理后数据(JSON格式)',
    rule_execution_results JSON COMMENT '规则执行结果',
    processing_status ENUM('SUCCESS', 'FAILED', 'PARTIAL', 'SKIPPED') NOT NULL COMMENT '处理状态',
    validation_errors JSON COMMENT '验证错误信息',
    business_errors JSON COMMENT '业务错误信息',
    dependency_ids JSON COMMENT '依赖的业务ID列表',
    processing_duration INT COMMENT '处理耗时(毫秒)',
    retry_count INT DEFAULT 0 COMMENT '重试次数',
    last_retry_time TIMESTAMP NULL COMMENT '最后重试时间',
    processor_node VARCHAR(100) COMMENT '处理节点',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    
    UNIQUE KEY uk_task_business (task_id, business_id),
    INDEX idx_task_id (task_id),
    INDEX idx_business_id (business_id),
    INDEX idx_processing_status (processing_status),
    INDEX idx_created_time (created_time),
    INDEX idx_retry_count (retry_count),
    INDEX idx_row_number (row_number)
) COMMENT='数据处理结果表';

-- 4. 依赖数据缓存表
CREATE TABLE dependency_data_cache (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    business_id VARCHAR(128) UNIQUE NOT NULL COMMENT '业务唯一ID',
    data_content JSON NOT NULL COMMENT '依赖数据内容',
    data_type VARCHAR(50) NOT NULL COMMENT '数据类型',
    source_task_id VARCHAR(64) NOT NULL COMMENT '来源任务ID',
    source_row_number BIGINT COMMENT '来源Excel行号',
    reference_count INT DEFAULT 0 COMMENT '被引用次数',
    cache_status ENUM('ACTIVE', 'EXPIRED', 'INVALID') NOT NULL DEFAULT 'ACTIVE' COMMENT '缓存状态',
    priority INT DEFAULT 0 COMMENT '优先级',
    expire_time TIMESTAMP NOT NULL COMMENT '过期时间',
    last_accessed_time TIMESTAMP COMMENT '最后访问时间',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    
    INDEX idx_business_id (business_id),
    INDEX idx_source_task_id (source_task_id),
    INDEX idx_expire_time (expire_time),
    INDEX idx_cache_status (cache_status),
    INDEX idx_data_type (data_type),
    INDEX idx_priority_status (priority, cache_status),
    INDEX idx_created_time (created_time)
) COMMENT='依赖数据缓存表';

-- 5. 规则执行日志表
CREATE TABLE rule_execution_logs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    task_id VARCHAR(64) NOT NULL COMMENT '任务ID',
    business_id VARCHAR(128) NOT NULL COMMENT '业务ID',
    rule_name VARCHAR(100) NOT NULL COMMENT '规则名称',
    rule_type VARCHAR(50) NOT NULL COMMENT '规则类型',
    rule_version VARCHAR(20) COMMENT '规则版本',
    execution_status ENUM('SUCCESS', 'FAILED', 'SKIPPED') NOT NULL COMMENT '执行状态',
    execution_duration INT COMMENT '执行耗时(毫秒)',
    input_data JSON COMMENT '输入数据',
    output_data JSON COMMENT '输出数据',
    error_message TEXT COMMENT '错误信息',
    execution_context JSON COMMENT '执行上下文',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    
    INDEX idx_task_business (task_id, business_id),
    INDEX idx_rule_name (rule_name),
    INDEX idx_rule_type (rule_type),
    INDEX idx_execution_status (execution_status),
    INDEX idx_created_time (created_time)
) COMMENT='规则执行日志表';

-- 6. 系统配置表
CREATE TABLE system_config (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    config_key VARCHAR(100) UNIQUE NOT NULL COMMENT '配置键',
    config_value TEXT NOT NULL COMMENT '配置值',
    config_type ENUM('STRING', 'NUMBER', 'BOOLEAN', 'JSON') NOT NULL DEFAULT 'STRING' COMMENT '配置类型',
    config_group VARCHAR(50) NOT NULL COMMENT '配置分组',
    description VARCHAR(500) COMMENT '配置描述',
    is_encrypted BOOLEAN DEFAULT FALSE COMMENT '是否加密',
    is_active BOOLEAN DEFAULT TRUE COMMENT '是否激活',
    created_by VARCHAR(100) COMMENT '创建者',
    updated_by VARCHAR(100) COMMENT '更新者',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    
    INDEX idx_config_key (config_key),
    INDEX idx_config_group (config_group),
    INDEX idx_is_active (is_active)
) COMMENT='系统配置表';

-- 7. 错误重试记录表
CREATE TABLE error_retry_records (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    task_id VARCHAR(64) NOT NULL COMMENT '任务ID',
    business_id VARCHAR(128) COMMENT '业务ID',
    retry_type ENUM('DEPENDENCY_RETRY', 'PROCESSING_RETRY', 'STORAGE_RETRY') NOT NULL COMMENT '重试类型',
    retry_reason VARCHAR(200) NOT NULL COMMENT '重试原因',
    retry_count INT DEFAULT 0 COMMENT '重试次数',
    max_retry_count INT DEFAULT 5 COMMENT '最大重试次数',
    next_retry_time TIMESTAMP NOT NULL COMMENT '下次重试时间',
    retry_interval INT NOT NULL COMMENT '重试间隔(秒)',
    retry_data JSON COMMENT '重试相关数据',
    retry_status ENUM('PENDING', 'PROCESSING', 'SUCCESS', 'FAILED', 'ABANDONED') NOT NULL DEFAULT 'PENDING' COMMENT '重试状态',
    error_message TEXT COMMENT '错误信息',
    last_retry_time TIMESTAMP COMMENT '最后重试时间',
    created_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    
    INDEX idx_task_id (task_id),
    INDEX idx_business_id (business_id),
    INDEX idx_retry_type (retry_type),
    INDEX idx_retry_status (retry_status),
    INDEX idx_next_retry_time (next_retry_time),
    INDEX idx_created_time (created_time)
) COMMENT='错误重试记录表';

-- 创建视图：任务统计视图
CREATE VIEW task_statistics AS
SELECT 
    tp.task_id,
    tp.task_type,
    tp.task_status,
    tp.total_records,
    tp.processed_records,
    tp.success_records,
    tp.failed_records,
    tp.progress_percentage,
    tp.started_time,
    tp.completed_time,
    TIMESTAMPDIFF(SECOND, tp.started_time, COALESCE(tp.completed_time, NOW())) as duration_seconds,
    fur.file_name,
    fur.file_size,
    fur.uploaded_by
FROM task_progress tp
LEFT JOIN file_upload_records fur ON tp.file_upload_id = fur.id
WHERE tp.parent_task_id IS NULL;

-- 插入初始配置数据
INSERT INTO system_config (config_key, config_value, config_type, config_group, description) VALUES
('file.processing.batch_size', '1000', 'NUMBER', 'processing', '文件处理批次大小'),
('file.processing.max_retry', '3', 'NUMBER', 'processing', '最大重试次数'),
('file.processing.retry_delay', '300', 'NUMBER', 'processing', '重试延迟时间(秒)'),
('dependency.cache.expire_hours', '24', 'NUMBER', 'cache', '依赖数据缓存过期时间(小时)'),
('thread.pool.core_size', '10', 'NUMBER', 'thread', '线程池核心大小'),
('thread.pool.max_size', '50', 'NUMBER', 'thread', '线程池最大大小'),
('kafka.consumer.batch_size', '500', 'NUMBER', 'kafka', 'Kafka消费批次大小'),
('s3.upload.chunk_size', '10485760', 'NUMBER', 's3', 'S3上传分片大小(字节)');

-- 创建存储过程：清理过期数据
DELIMITER //
CREATE PROCEDURE CleanExpiredData()
BEGIN
    DECLARE CONTINUE HANDLER FOR SQLEXCEPTION ROLLBACK;
    
    START TRANSACTION;
    
    -- 清理过期的依赖数据缓存
    DELETE FROM dependency_data_cache 
    WHERE expire_time < NOW() AND cache_status = 'EXPIRED';
    
    -- 清理7天前的规则执行日志
    DELETE FROM rule_execution_logs 
    WHERE created_time < DATE_SUB(NOW(), INTERVAL 7 DAY);
    
    -- 清理30天前已完成的任务进度记录
    DELETE FROM task_progress 
    WHERE task_status = 'COMPLETED' 
    AND completed_time < DATE_SUB(NOW(), INTERVAL 30 DAY);
    
    -- 清理已放弃的重试记录
    DELETE FROM error_retry_records 
    WHERE retry_status = 'ABANDONED' 
    AND updated_time < DATE_SUB(NOW(), INTERVAL 7 DAY);
    
    COMMIT;
END //
DELIMITER ;

-- 创建定时清理事件
CREATE EVENT IF NOT EXISTS clean_expired_data_event
ON SCHEDULE EVERY 1 DAY
STARTS CURRENT_TIMESTAMP
DO CALL CleanExpiredData();