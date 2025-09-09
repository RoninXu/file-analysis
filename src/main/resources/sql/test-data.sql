-- 测试数据插入脚本
USE file_analysis;

-- 插入测试文件上传记录
INSERT INTO file_upload_records (
    upload_id, file_name, file_size, file_type, s3_bucket, s3_key, 
    upload_status, total_chunks, completed_chunks, upload_progress,
    upload_start_time, upload_end_time, uploaded_by, ip_address
) VALUES 
('upload_001', 'test_data_10k.xlsx', 52428800, 'xlsx', 'file-analysis-dev-bucket', 'uploads/2024/01/test_data_10k.xlsx',
 'COMPLETED', 50, 50, 100.00, '2024-01-15 09:00:00', '2024-01-15 09:05:30', 'test_user', '192.168.1.100'),
 
('upload_002', 'business_data_5k.xlsx', 26214400, 'xlsx', 'file-analysis-dev-bucket', 'uploads/2024/01/business_data_5k.xlsx',
 'COMPLETED', 25, 25, 100.00, '2024-01-15 10:00:00', '2024-01-15 10:02:45', 'admin', '192.168.1.101'),
 
('upload_003', 'large_dataset.xlsx', 104857600, 'xlsx', 'file-analysis-dev-bucket', 'uploads/2024/01/large_dataset.xlsx',
 'UPLOADING', 100, 75, 75.00, '2024-01-15 11:00:00', NULL, 'data_analyst', '192.168.1.102');

-- 插入测试任务进度记录
INSERT INTO task_progress (
    task_id, file_upload_id, task_type, task_status, total_records,
    processed_records, success_records, failed_records, progress_percentage,
    processing_rate, retry_count, execution_node, started_time, completed_time
) VALUES 
('task_parse_001', 1, 'FILE_PARSING', 'COMPLETED', 10000, 10000, 10000, 0, 100.00,
 125.50, 0, 'node-01', '2024-01-15 09:06:00', '2024-01-15 09:07:20'),
 
('task_process_001', 1, 'DATA_PROCESSING', 'COMPLETED', 10000, 10000, 9850, 150, 100.00,
 98.75, 0, 'node-01', '2024-01-15 09:07:30', '2024-01-15 09:09:15'),
 
('task_parse_002', 2, 'FILE_PARSING', 'COMPLETED', 5000, 5000, 5000, 0, 100.00,
 156.25, 0, 'node-02', '2024-01-15 10:03:00', '2024-01-15 10:03:32'),
 
('task_process_002', 2, 'DATA_PROCESSING', 'RUNNING', 5000, 3200, 3150, 50, 64.00,
 105.33, 0, 'node-02', '2024-01-15 10:03:40', NULL),
 
('task_parse_003', 3, 'FILE_PARSING', 'PENDING', 0, 0, 0, 0, 0.00,
 NULL, 0, NULL, NULL, NULL);

-- 插入测试数据处理结果
INSERT INTO data_processing_results (
    task_id, business_id, row_number, source_data, processed_data,
    processing_status, processing_duration, processor_node
) VALUES 
('task_process_001', 'BIZ_001', 2, 
 '{"id": "BIZ_001", "name": "Product A", "price": 100, "category": "Electronics"}',
 '{"id": "BIZ_001", "name": "Product A", "price": 100, "category": "Electronics", "tax": 8.0, "total": 108.0}',
 'SUCCESS', 45, 'node-01'),
 
('task_process_001', 'BIZ_002', 3, 
 '{"id": "BIZ_002", "name": "Product B", "price": 200, "category": "Books"}',
 '{"id": "BIZ_002", "name": "Product B", "price": 200, "category": "Books", "tax": 0.0, "total": 200.0}',
 'SUCCESS', 32, 'node-01'),
 
('task_process_001', 'BIZ_003', 4, 
 '{"id": "BIZ_003", "name": "Product C", "price": null, "category": "Electronics"}',
 NULL,
 'FAILED', 78, 'node-01'),
 
('task_process_002', 'BIZ_004', 2, 
 '{"id": "BIZ_004", "name": "Service A", "amount": 500, "type": "Consulting"}',
 '{"id": "BIZ_004", "name": "Service A", "amount": 500, "type": "Consulting", "commission": 50.0, "net": 450.0}',
 'SUCCESS', 52, 'node-02');

-- 插入测试依赖数据缓存
INSERT INTO dependency_data_cache (
    business_id, data_content, data_type, source_task_id, source_row_number,
    reference_count, priority, expire_time, last_accessed_time
) VALUES 
('DEP_001', 
 '{"id": "DEP_001", "tax_rate": 0.08, "category": "Electronics", "region": "US"}',
 'TAX_CONFIG', 'task_parse_001', 1, 125, 1, 
 DATE_ADD(NOW(), INTERVAL 24 HOUR), NOW()),
 
('DEP_002', 
 '{"id": "DEP_002", "tax_rate": 0.0, "category": "Books", "region": "US"}',
 'TAX_CONFIG', 'task_parse_001', 1, 89, 2, 
 DATE_ADD(NOW(), INTERVAL 24 HOUR), NOW()),
 
('DEP_003', 
 '{"id": "DEP_003", "commission_rate": 0.1, "service_type": "Consulting", "tier": "Premium"}',
 'COMMISSION_CONFIG', 'task_parse_002', 1, 45, 3, 
 DATE_ADD(NOW(), INTERVAL 24 HOUR), NOW());

-- 插入测试规则执行日志
INSERT INTO rule_execution_logs (
    task_id, business_id, rule_name, rule_type, rule_version,
    execution_status, execution_duration, input_data, output_data
) VALUES 
('task_process_001', 'BIZ_001', 'TaxCalculationRule', 'CALCULATION', '1.0',
 'SUCCESS', 15, 
 '{"price": 100, "category": "Electronics"}',
 '{"tax": 8.0, "total": 108.0}'),
 
('task_process_001', 'BIZ_002', 'TaxCalculationRule', 'CALCULATION', '1.0',
 'SUCCESS', 12, 
 '{"price": 200, "category": "Books"}',
 '{"tax": 0.0, "total": 200.0}'),
 
('task_process_001', 'BIZ_003', 'DataValidationRule', 'VALIDATION', '1.0',
 'FAILED', 8, 
 '{"price": null, "category": "Electronics"}',
 '{"error": "Price cannot be null"}'),
 
('task_process_002', 'BIZ_004', 'CommissionCalculationRule', 'CALCULATION', '1.0',
 'SUCCESS', 18, 
 '{"amount": 500, "type": "Consulting"}',
 '{"commission": 50.0, "net": 450.0}');

-- 插入测试错误重试记录
INSERT INTO error_retry_records (
    task_id, business_id, retry_type, retry_reason, retry_count, max_retry_count,
    next_retry_time, retry_interval, retry_status, error_message
) VALUES 
('task_process_001', 'BIZ_005', 'DEPENDENCY_RETRY', 'Dependency data not found: DEP_004', 
 1, 5, DATE_ADD(NOW(), INTERVAL 5 MINUTE), 300, 'PENDING', 
 'Required dependency DEP_004 not found in cache'),
 
('task_process_001', 'BIZ_006', 'PROCESSING_RETRY', 'Rule execution timeout', 
 2, 3, DATE_ADD(NOW(), INTERVAL 10 MINUTE), 600, 'PENDING', 
 'TaxCalculationRule execution timeout after 30 seconds'),
 
('task_process_002', 'BIZ_007', 'STORAGE_RETRY', 'Database connection failed', 
 0, 5, DATE_ADD(NOW(), INTERVAL 2 MINUTE), 120, 'PENDING', 
 'Failed to insert into data_processing_results: Connection timeout');

-- 更新系统配置为开发环境配置
UPDATE system_config SET config_value = '500' WHERE config_key = 'file.processing.batch_size';
UPDATE system_config SET config_value = '5' WHERE config_key = 'file.processing.max_retry';
UPDATE system_config SET config_value = '5242880' WHERE config_key = 's3.upload.chunk_size';

-- 验证数据插入
SELECT '=== 文件上传记录统计 ===' as info;
SELECT 
    upload_status,
    COUNT(*) as count,
    AVG(upload_progress) as avg_progress
FROM file_upload_records 
GROUP BY upload_status;

SELECT '=== 任务进度统计 ===' as info;
SELECT 
    task_type,
    task_status,
    COUNT(*) as count,
    AVG(progress_percentage) as avg_progress
FROM task_progress 
GROUP BY task_type, task_status;

SELECT '=== 数据处理结果统计 ===' as info;
SELECT 
    processing_status,
    COUNT(*) as count,
    AVG(processing_duration) as avg_duration
FROM data_processing_results 
GROUP BY processing_status;

SELECT '=== 依赖数据缓存统计 ===' as info;
SELECT 
    data_type,
    cache_status,
    COUNT(*) as count,
    AVG(reference_count) as avg_references
FROM dependency_data_cache 
GROUP BY data_type, cache_status;

SELECT '=== 重试记录统计 ===' as info;
SELECT 
    retry_type,
    retry_status,
    COUNT(*) as count,
    AVG(retry_count) as avg_retries
FROM error_retry_records 
GROUP BY retry_type, retry_status;