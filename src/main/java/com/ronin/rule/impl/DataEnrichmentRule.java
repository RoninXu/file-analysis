package com.ronin.rule.impl;

import com.ronin.model.DataRecord;
import com.ronin.rule.DataProcessingRule;
import com.ronin.rule.RuleExecutionContext;
import com.ronin.rule.RuleExecutionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
@Order(3)
public class DataEnrichmentRule implements DataProcessingRule {

    private static final Logger log = LoggerFactory.getLogger(DataEnrichmentRule.class);

    @Override
    public boolean isApplicable(RuleExecutionContext context) {
        DataRecord record = context.getDataRecord();
        return Boolean.TRUE.equals(context.getContextData("validation_passed")) &&
               Boolean.TRUE.equals(context.getContextData("business_logic_processed"));
    }

    @Override
    public RuleExecutionResult execute(RuleExecutionContext context) {
        DataRecord record = context.getDataRecord();
        Map<String, Object> dependencies = context.getDependencies();

        try {
            log.debug("执行数据增强规则: businessId={}", record.getBusinessId());

            // 创建增强的属性映射
            Map<String, Object> enrichedAttributes = enrichData(record, dependencies, context);

            // 更新记录的属性
            DataRecord updatedRecord = record; // 在实际实现中应该创建副本
            updatedRecord.setAttributes(enrichedAttributes);

            return RuleExecutionResult.builder()
                    .success(true)
                    .updatedRecord(updatedRecord)
                    .contextUpdate("data_enriched", true)
                    .contextUpdate("enriched_attributes_count", enrichedAttributes.size())
                    .build();

        } catch (Exception e) {
            log.error("数据增强处理失败: businessId={}", record.getBusinessId(), e);
            return RuleExecutionResult.failure("数据增强处理失败: " + e.getMessage());
        }
    }

    @Override
    public int getPriority() {
        return 3; // 在业务逻辑处理之后执行
    }

    @Override
    public String getRuleName() {
        return "DataEnrichmentRule";
    }

    @Override
    public String getDescription() {
        return "数据增强规则，为数据记录添加额外的属性和元数据";
    }

    private Map<String, Object> enrichData(DataRecord record, Map<String, Object> dependencies, RuleExecutionContext context) {
        Map<String, Object> attributes = new HashMap<>();

        // 1. 添加基础元数据
        attributes.put("processed_timestamp", System.currentTimeMillis());
        attributes.put("source_row", record.getRowNumber());
        attributes.put("content_length", record.getContent() != null ? record.getContent().length() : 0);
        attributes.put("has_dependencies", record.getDependencyIds() != null && !record.getDependencyIds().isEmpty());
        attributes.put("dependency_count", record.getDependencyIds() != null ? record.getDependencyIds().size() : 0);

        // 2. 添加计算相关属性
        Object calculatedValue = context.getContextData("calculated_value");
        if (calculatedValue != null) {
            attributes.put("has_calculated_value", true);
            attributes.put("calculated_value_type", calculatedValue.getClass().getSimpleName());
            
            // 如果计算值是数字，添加数值分析
            if (calculatedValue instanceof Number) {
                Number numValue = (Number) calculatedValue;
                attributes.put("is_positive", numValue.doubleValue() > 0);
                attributes.put("is_zero", numValue.doubleValue() == 0);
                attributes.put("absolute_value", Math.abs(numValue.doubleValue()));
            }
        }

        // 3. 添加依赖数据分析
        if (!dependencies.isEmpty()) {
            analyzeDependencies(attributes, dependencies);
        }

        // 4. 添加内容分析
        analyzeContent(attributes, record.getContent());

        // 5. 添加处理统计信息
        addProcessingStats(attributes, context);

        return attributes;
    }

    private void analyzeDependencies(Map<String, Object> attributes, Map<String, Object> dependencies) {
        int businessDataDeps = 0;
        int referenceDataDeps = 0;
        int lookupDataDeps = 0;

        for (Object dep : dependencies.values()) {
            if (dep instanceof DataRecord) {
                DataRecord depRecord = (DataRecord) dep;
                switch (depRecord.getType()) {
                    case "BUSINESS_DATA":
                        businessDataDeps++;
                        break;
                    case "REFERENCE_DATA":
                        referenceDataDeps++;
                        break;
                    case "LOOKUP_DATA":
                        lookupDataDeps++;
                        break;
                }
            }
        }

        attributes.put("business_data_deps", businessDataDeps);
        attributes.put("reference_data_deps", referenceDataDeps);
        attributes.put("lookup_data_deps", lookupDataDeps);
        attributes.put("total_resolved_deps", dependencies.size());
    }

    private void analyzeContent(Map<String, Object> attributes, String content) {
        if (content == null) {
            attributes.put("content_empty", true);
            return;
        }

        attributes.put("content_empty", false);
        attributes.put("content_words", content.split("\\s+").length);
        attributes.put("content_has_numbers", content.matches(".*\\d.*"));
        attributes.put("content_has_special_chars", content.matches(".*[^a-zA-Z0-9\\s].*"));
        attributes.put("content_is_json", content.trim().startsWith("{") && content.trim().endsWith("}"));
        attributes.put("content_is_xml", content.trim().startsWith("<") && content.trim().endsWith(">"));
        
        // 分析内容类型
        if (content.matches("^\\d+(\\.\\d+)?$")) {
            attributes.put("content_type", "NUMERIC");
        } else if (content.matches("^\\d{4}-\\d{2}-\\d{2}.*")) {
            attributes.put("content_type", "DATE");
        } else if (content.contains("@") && content.contains(".")) {
            attributes.put("content_type", "EMAIL");
        } else {
            attributes.put("content_type", "TEXT");
        }
    }

    private void addProcessingStats(Map<String, Object> attributes, RuleExecutionContext context) {
        // 添加处理过程中的统计信息
        Long validationTime = (Long) context.getContextData("validation_time");
        if (validationTime != null) {
            attributes.put("validation_duration", System.currentTimeMillis() - validationTime);
        }

        // 添加上下文数据数量
        attributes.put("context_data_count", context.getAllContextData().size());

        // 添加处理状态标记
        attributes.put("validation_passed", context.getContextData("validation_passed"));
        attributes.put("business_logic_processed", context.getContextData("business_logic_processed"));
    }
}