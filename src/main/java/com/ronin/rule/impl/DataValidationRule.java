package com.ronin.rule.impl;

import com.ronin.model.DataRecord;
import com.ronin.rule.DataProcessingRule;
import com.ronin.rule.RuleExecutionContext;
import com.ronin.rule.RuleExecutionResult;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Component
@Order(1)
public class DataValidationRule implements DataProcessingRule {

    @Override
    public boolean isApplicable(RuleExecutionContext context) {
        return true; // 数据验证对所有记录都适用
    }

    @Override
    public RuleExecutionResult execute(RuleExecutionContext context) {
        DataRecord record = context.getDataRecord();
        List<String> errors = new ArrayList<>();

        // 验证必填字段
        errors.addAll(validateRequiredFields(record));

        // 验证数据格式
        errors.addAll(validateDataFormat(record));

        // 验证业务规则
        errors.addAll(validateBusinessRules(record));

        if (!errors.isEmpty()) {
            return RuleExecutionResult.failure(errors);
        }

        // 设置上下文数据表示验证已通过
        return RuleExecutionResult.builder()
                .success(true)
                .contextUpdate("validation_passed", true)
                .contextUpdate("validation_time", System.currentTimeMillis())
                .build();
    }

    @Override
    public int getPriority() {
        return 1; // 最高优先级，首先执行验证
    }

    @Override
    public String getRuleName() {
        return "DataValidationRule";
    }

    @Override
    public String getDescription() {
        return "数据有效性验证规则，检查必填字段和数据格式";
    }

    private List<String> validateRequiredFields(DataRecord record) {
        List<String> errors = new ArrayList<>();

        if (!StringUtils.hasText(record.getBusinessId())) {
            errors.add("业务ID不能为空");
        }

        if (!StringUtils.hasText(record.getType())) {
            errors.add("数据类型不能为空");
        }

        if (!StringUtils.hasText(record.getContent())) {
            errors.add("数据内容不能为空");
        }

        return errors;
    }

    private List<String> validateDataFormat(DataRecord record) {
        List<String> errors = new ArrayList<>();

        // 验证业务ID格式
        if (StringUtils.hasText(record.getBusinessId())) {
            if (record.getBusinessId().length() > 128) {
                errors.add("业务ID长度不能超过128个字符");
            }
            
            if (!record.getBusinessId().matches("^[A-Za-z0-9_-]+$")) {
                errors.add("业务ID只能包含字母、数字、下划线和连字符");
            }
        }

        // 验证数据类型格式
        if (StringUtils.hasText(record.getType())) {
            String[] validTypes = {"BUSINESS_DATA", "REFERENCE_DATA", "LOOKUP_DATA", "CONFIG_DATA"};
            boolean isValidType = false;
            for (String validType : validTypes) {
                if (validType.equals(record.getType())) {
                    isValidType = true;
                    break;
                }
            }
            if (!isValidType) {
                errors.add("无效的数据类型: " + record.getType());
            }
        }

        return errors;
    }

    private List<String> validateBusinessRules(DataRecord record) {
        List<String> errors = new ArrayList<>();

        // 验证依赖ID格式
        if (StringUtils.hasText(record.getDependencyIdsStr())) {
            String[] depIds = record.getDependencyIdsStr().split(",");
            for (String depId : depIds) {
                String trimmedId = depId.trim();
                if (trimmedId.length() > 128) {
                    errors.add("依赖ID长度不能超过128个字符: " + trimmedId);
                }
                
                if (!trimmedId.matches("^[A-Za-z0-9_-]+$")) {
                    errors.add("依赖ID格式无效: " + trimmedId);
                }
            }
        }

        // 验证内容长度
        if (StringUtils.hasText(record.getContent())) {
            if (record.getContent().length() > 10000) {
                errors.add("数据内容长度不能超过10000个字符");
            }
        }

        return errors;
    }
}