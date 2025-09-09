package com.ronin.rule.impl;

import com.ronin.model.DataRecord;
import com.ronin.rule.DataProcessingRule;
import com.ronin.rule.RuleExecutionContext;
import com.ronin.rule.RuleExecutionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

@Component
@Order(2)
public class BusinessLogicRule implements DataProcessingRule {

    private static final Logger log = LoggerFactory.getLogger(BusinessLogicRule.class);

    @Override
    public boolean isApplicable(RuleExecutionContext context) {
        DataRecord record = context.getDataRecord();
        return "BUSINESS_DATA".equals(record.getType()) && 
               Boolean.TRUE.equals(context.getContextData("validation_passed"));
    }

    @Override
    public RuleExecutionResult execute(RuleExecutionContext context) {
        DataRecord record = context.getDataRecord();
        Map<String, Object> dependencies = context.getDependencies();

        try {
            log.debug("执行业务逻辑规则: businessId={}", record.getBusinessId());

            // 根据业务类型执行不同的处理逻辑
            Object calculatedValue = calculateBusinessValue(record, dependencies);
            
            // 更新记录
            DataRecord updatedRecord = new DataRecord();
            updatedRecord.setBusinessId(record.getBusinessId());
            updatedRecord.setType(record.getType());
            updatedRecord.setContent(record.getContent());
            updatedRecord.setCalculatedValue(calculatedValue);
            updatedRecord.setProcessingStatus(DataRecord.ProcessingStatus.SUCCESS);

            return RuleExecutionResult.builder()
                    .success(true)
                    .updatedRecord(updatedRecord)
                    .contextUpdate("business_logic_processed", true)
                    .contextUpdate("calculated_value", calculatedValue)
                    .build();

        } catch (Exception e) {
            log.error("业务逻辑处理失败: businessId={}", record.getBusinessId(), e);
            return RuleExecutionResult.failure("业务逻辑处理失败: " + e.getMessage());
        }
    }

    @Override
    public int getPriority() {
        return 2; // 在数据验证之后执行
    }

    @Override
    public String getRuleName() {
        return "BusinessLogicRule";
    }

    @Override
    public String getDescription() {
        return "业务逻辑处理规则，执行具体的业务计算和处理";
    }

    private Object calculateBusinessValue(DataRecord record, Map<String, Object> dependencies) {
        // 这里实现具体的业务计算逻辑
        // 示例：根据记录内容和依赖数据计算值

        String content = record.getContent();
        if (content == null) {
            return null;
        }

        try {
            // 示例1：如果内容是数字，进行数学计算
            if (content.matches("^\\d+(\\.\\d+)?$")) {
                BigDecimal value = new BigDecimal(content);
                
                // 如果有依赖数据，进行相关计算
                if (!dependencies.isEmpty()) {
                    for (Object depData : dependencies.values()) {
                        if (depData instanceof DataRecord) {
                            DataRecord depRecord = (DataRecord) depData;
                            if (depRecord.getCalculatedValue() instanceof Number) {
                                BigDecimal depValue = new BigDecimal(depRecord.getCalculatedValue().toString());
                                value = value.multiply(depValue);
                            }
                        }
                    }
                }
                
                return value;
            }

            // 示例2：如果内容是文本，进行文本处理
            if (content.startsWith("TEXT:")) {
                String textValue = content.substring(5).trim().toUpperCase();
                
                // 根据依赖数据进行文本转换
                if (!dependencies.isEmpty()) {
                    for (Map.Entry<String, Object> entry : dependencies.entrySet()) {
                        if (entry.getValue() instanceof DataRecord) {
                            DataRecord depRecord = (DataRecord) entry.getValue();
                            if (depRecord.getType().equals("LOOKUP_DATA")) {
                                // 根据查找数据替换文本值
                                textValue = textValue.replace(entry.getKey(), depRecord.getContent());
                            }
                        }
                    }
                }
                
                return textValue;
            }

            // 示例3：默认处理逻辑
            return processDefaultBusinessLogic(record, dependencies);

        } catch (NumberFormatException e) {
            log.warn("数值格式错误: businessId={}, content={}", record.getBusinessId(), content);
            return content; // 返回原始内容
        }
    }

    private Object processDefaultBusinessLogic(DataRecord record, Map<String, Object> dependencies) {
        // 默认的业务处理逻辑
        StringBuilder result = new StringBuilder();
        result.append("PROCESSED:");
        result.append(record.getContent());

        // 添加依赖信息
        if (!dependencies.isEmpty()) {
            result.append("|DEPS:");
            result.append(dependencies.size());
        }

        // 添加时间戳
        result.append("|TIME:");
        result.append(System.currentTimeMillis());

        return result.toString();
    }
}