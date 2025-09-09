package com.ronin.service;

import com.ronin.model.DataRecord;
import com.ronin.rule.DataProcessingRule;
import com.ronin.rule.RuleExecutionContext;
import com.ronin.rule.RuleExecutionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class RuleEngineService {

    private static final Logger log = LoggerFactory.getLogger(RuleEngineService.class);

    private final List<DataProcessingRule> rules;

    @Autowired
    public RuleEngineService(List<DataProcessingRule> rules) {
        // 按优先级排序规则
        this.rules = rules.stream()
                .sorted(Comparator.comparingInt(DataProcessingRule::getPriority))
                .collect(java.util.stream.Collectors.toList());
        
        log.info("初始化规则引擎，共加载 {} 个规则", rules.size());
        if (log.isDebugEnabled()) {
            rules.forEach(rule -> log.debug("加载规则: {} (优先级: {})", 
                    rule.getRuleName(), rule.getPriority()));
        }
    }

    /**
     * 执行所有适用的规则
     */
    public DataProcessingService.ProcessingResult executeRules(DataRecord record, Map<String, Object> dependencies) {
        RuleExecutionContext context = new RuleExecutionContext(record, dependencies);
        
        log.debug("开始执行规则引擎: businessId={}, rulesCount={}", 
                 record.getBusinessId(), rules.size());

        int executedRules = 0;
        int successfulRules = 0;

        try {
            for (DataProcessingRule rule : rules) {
                if (rule.isApplicable(context)) {
                    log.debug("执行规则: businessId={}, rule={}", 
                             record.getBusinessId(), rule.getRuleName());
                    
                    try {
                        RuleExecutionResult result = rule.execute(context);
                        executedRules++;
                        
                        if (result != null) {
                            context.applyResult(result);
                            
                            if (result.isSuccess()) {
                                successfulRules++;
                            } else {
                                log.warn("规则执行失败: businessId={}, rule={}, error={}", 
                                        record.getBusinessId(), rule.getRuleName(), result.getErrorMessage());
                            }
                            
                            // 检查是否需要停止执行后续规则
                            if (result.shouldStopExecution()) {
                                log.debug("规则要求停止执行: businessId={}, rule={}", 
                                         record.getBusinessId(), rule.getRuleName());
                                break;
                            }
                        }
                        
                    } catch (Exception e) {
                        log.error("规则执行异常: businessId={}, rule={}", 
                                 record.getBusinessId(), rule.getRuleName(), e);
                        
                        // 设置错误信息到记录中
                        String errorMessage = String.format("规则执行异常: %s - %s", 
                                rule.getRuleName(), e.getMessage());
                        record.setErrorMessage(errorMessage);
                        break;
                    }
                } else {
                    log.trace("规则不适用: businessId={}, rule={}", 
                             record.getBusinessId(), rule.getRuleName());
                }
            }
            
            log.debug("规则引擎执行完成: businessId={}, executedRules={}, successfulRules={}", 
                     record.getBusinessId(), executedRules, successfulRules);
                     
        } catch (Exception e) {
            log.error("规则引擎执行异常: businessId={}", record.getBusinessId(), e);
            record.setErrorMessage("规则引擎执行异常: " + e.getMessage());
        }

        // 返回最终处理结果
        DataProcessingService.ProcessingResult finalResult = context.getFinalResult();
        
        // 添加执行统计信息到元数据
        finalResult.getMetadata().put("executedRules", executedRules);
        finalResult.getMetadata().put("successfulRules", successfulRules);
        finalResult.getMetadata().put("totalRules", rules.size());
        
        return finalResult;
    }

    /**
     * 获取所有已注册的规则信息
     */
    public List<RuleInfo> getAllRulesInfo() {
        return rules.stream()
                .map(rule -> new RuleInfo(
                        rule.getRuleName(),
                        rule.getDescription(),
                        rule.getPriority(),
                        rule.getClass().getName()
                ))
                .collect(java.util.stream.Collectors.toList());
    }

    /**
     * 根据名称查找规则
     */
    public DataProcessingRule findRuleByName(String ruleName) {
        return rules.stream()
                .filter(rule -> rule.getRuleName().equals(ruleName))
                .findFirst()
                .orElse(null);
    }

    /**
     * 测试特定规则的执行
     */
    public RuleExecutionResult testRule(String ruleName, DataRecord record, Map<String, Object> dependencies) {
        DataProcessingRule rule = findRuleByName(ruleName);
        if (rule == null) {
            return RuleExecutionResult.failure("规则不存在: " + ruleName);
        }

        RuleExecutionContext context = new RuleExecutionContext(record, dependencies);
        
        if (!rule.isApplicable(context)) {
            return RuleExecutionResult.failure("规则不适用于当前数据");
        }

        try {
            return rule.execute(context);
        } catch (Exception e) {
            log.error("测试规则执行异常: ruleName={}, businessId={}", 
                     ruleName, record.getBusinessId(), e);
            return RuleExecutionResult.failure("规则执行异常: " + e.getMessage());
        }
    }

    /**
     * 规则信息类
     */
    public static class RuleInfo {
        private final String name;
        private final String description;
        private final int priority;
        private final String className;

        public RuleInfo(String name, String description, int priority, String className) {
            this.name = name;
            this.description = description;
            this.priority = priority;
            this.className = className;
        }

        // Getters
        public String getName() { return name; }
        public String getDescription() { return description; }
        public int getPriority() { return priority; }
        public String getClassName() { return className; }
    }
}