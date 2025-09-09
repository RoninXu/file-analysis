package com.ronin.rule;

public interface DataProcessingRule {
    
    /**
     * 判断规则是否适用于当前上下文
     * @param context 规则执行上下文
     * @return true如果规则适用，false否则
     */
    boolean isApplicable(RuleExecutionContext context);
    
    /**
     * 执行规则
     * @param context 规则执行上下文
     * @return 规则执行结果
     */
    RuleExecutionResult execute(RuleExecutionContext context);
    
    /**
     * 获取规则优先级，数字越小优先级越高
     * @return 优先级值
     */
    int getPriority();
    
    /**
     * 获取规则名称
     * @return 规则名称
     */
    default String getRuleName() {
        return this.getClass().getSimpleName();
    }
    
    /**
     * 获取规则描述
     * @return 规则描述
     */
    default String getDescription() {
        return "数据处理规则";
    }
}