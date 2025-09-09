package com.ronin.rule;

import com.ronin.model.DataRecord;
import com.ronin.service.DataProcessingService.ProcessingResult;

import java.util.HashMap;
import java.util.Map;

public class RuleExecutionContext {
    private final DataRecord dataRecord;
    private final Map<String, Object> dependencies;
    private final Map<String, Object> contextData;
    private ProcessingResult finalResult;

    public RuleExecutionContext(DataRecord dataRecord, Map<String, Object> dependencies) {
        this.dataRecord = dataRecord;
        this.dependencies = dependencies != null ? dependencies : new HashMap<>();
        this.contextData = new HashMap<>();
    }

    public DataRecord getDataRecord() {
        return dataRecord;
    }

    public Map<String, Object> getDependencies() {
        return dependencies;
    }

    public Object getDependency(String key) {
        return dependencies.get(key);
    }

    public void setContextData(String key, Object value) {
        contextData.put(key, value);
    }

    public Object getContextData(String key) {
        return contextData.get(key);
    }

    public Map<String, Object> getAllContextData() {
        return new HashMap<>(contextData);
    }

    public void applyResult(RuleExecutionResult result) {
        if (result == null) {
            return;
        }

        // 更新数据记录
        if (result.getUpdatedRecord() != null) {
            // 这里可以根据需要更新dataRecord的字段
            if (result.getUpdatedRecord().getCalculatedValue() != null) {
                dataRecord.setCalculatedValue(result.getUpdatedRecord().getCalculatedValue());
            }
        }

        // 更新上下文数据
        if (result.getContextUpdates() != null) {
            contextData.putAll(result.getContextUpdates());
        }

        // 设置错误信息
        if (!result.isSuccess() && result.getErrorMessage() != null) {
            dataRecord.setErrorMessage(result.getErrorMessage());
        }
    }

    public ProcessingResult getFinalResult() {
        if (finalResult == null) {
            boolean success = dataRecord.getErrorMessage() == null;
            finalResult = new ProcessingResult(
                    dataRecord,
                    success,
                    dataRecord.getErrorMessage(),
                    new HashMap<>(contextData)
            );
        }
        return finalResult;
    }

    public void setFinalResult(ProcessingResult result) {
        this.finalResult = result;
    }

    @Override
    public String toString() {
        return "RuleExecutionContext{" +
                "businessId=" + (dataRecord != null ? dataRecord.getBusinessId() : "null") +
                ", dependencyCount=" + dependencies.size() +
                ", contextDataCount=" + contextData.size() +
                '}';
    }
}