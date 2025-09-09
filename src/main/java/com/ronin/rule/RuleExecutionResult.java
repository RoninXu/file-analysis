package com.ronin.rule;

import com.ronin.model.DataRecord;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RuleExecutionResult {
    private final boolean success;
    private final String errorMessage;
    private final List<String> errors;
    private final DataRecord updatedRecord;
    private final Map<String, Object> contextUpdates;
    private final boolean stopExecution;

    private RuleExecutionResult(boolean success, String errorMessage, List<String> errors,
                               DataRecord updatedRecord, Map<String, Object> contextUpdates,
                               boolean stopExecution) {
        this.success = success;
        this.errorMessage = errorMessage;
        this.errors = errors != null ? errors : Collections.emptyList();
        this.updatedRecord = updatedRecord;
        this.contextUpdates = contextUpdates != null ? contextUpdates : new HashMap<>();
        this.stopExecution = stopExecution;
    }

    // 成功结果的工厂方法
    public static RuleExecutionResult success() {
        return new RuleExecutionResult(true, null, null, null, null, false);
    }

    public static RuleExecutionResult success(DataRecord updatedRecord) {
        return new RuleExecutionResult(true, null, null, updatedRecord, null, false);
    }

    public static RuleExecutionResult success(DataRecord updatedRecord, Map<String, Object> contextUpdates) {
        return new RuleExecutionResult(true, null, null, updatedRecord, contextUpdates, false);
    }

    // 失败结果的工厂方法
    public static RuleExecutionResult failure(String errorMessage) {
        return new RuleExecutionResult(false, errorMessage, null, null, null, false);
    }

    public static RuleExecutionResult failure(List<String> errors) {
        String errorMessage = errors != null && !errors.isEmpty() ? 
                String.join("; ", errors) : "验证失败";
        return new RuleExecutionResult(false, errorMessage, errors, null, null, false);
    }

    // 带停止执行标志的结果
    public static RuleExecutionResult successAndStop() {
        return new RuleExecutionResult(true, null, null, null, null, true);
    }

    public static RuleExecutionResult successAndStop(DataRecord updatedRecord) {
        return new RuleExecutionResult(true, null, null, updatedRecord, null, true);
    }

    public static RuleExecutionResult failureAndStop(String errorMessage) {
        return new RuleExecutionResult(false, errorMessage, null, null, null, true);
    }

    // Builder模式
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private boolean success = true;
        private String errorMessage;
        private List<String> errors;
        private DataRecord updatedRecord;
        private Map<String, Object> contextUpdates;
        private boolean stopExecution = false;

        public Builder success(boolean success) {
            this.success = success;
            return this;
        }

        public Builder errorMessage(String errorMessage) {
            this.errorMessage = errorMessage;
            this.success = false;
            return this;
        }

        public Builder errors(List<String> errors) {
            this.errors = errors;
            this.success = false;
            return this;
        }

        public Builder updatedRecord(DataRecord updatedRecord) {
            this.updatedRecord = updatedRecord;
            return this;
        }

        public Builder contextUpdates(Map<String, Object> contextUpdates) {
            this.contextUpdates = contextUpdates;
            return this;
        }

        public Builder contextUpdate(String key, Object value) {
            if (this.contextUpdates == null) {
                this.contextUpdates = new HashMap<>();
            }
            this.contextUpdates.put(key, value);
            return this;
        }

        public Builder stopExecution(boolean stopExecution) {
            this.stopExecution = stopExecution;
            return this;
        }

        public RuleExecutionResult build() {
            return new RuleExecutionResult(success, errorMessage, errors, 
                    updatedRecord, contextUpdates, stopExecution);
        }
    }

    // Getters
    public boolean isSuccess() {
        return success;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public List<String> getErrors() {
        return errors;
    }

    public DataRecord getUpdatedRecord() {
        return updatedRecord;
    }

    public Map<String, Object> getContextUpdates() {
        return contextUpdates;
    }

    public boolean shouldStopExecution() {
        return stopExecution;
    }

    @Override
    public String toString() {
        return "RuleExecutionResult{" +
                "success=" + success +
                ", errorMessage='" + errorMessage + '\'' +
                ", errorsCount=" + errors.size() +
                ", hasUpdatedRecord=" + (updatedRecord != null) +
                ", contextUpdatesCount=" + contextUpdates.size() +
                ", stopExecution=" + stopExecution +
                '}';
    }
}