package com.ronin.model;

import com.alibaba.excel.annotation.ExcelProperty;

import java.util.List;
import java.util.Map;

public class DataRecord {
    @ExcelProperty("业务ID")
    private String businessId;
    
    @ExcelProperty("数据类型")
    private String type;
    
    @ExcelProperty("数据内容")
    private String content;
    
    @ExcelProperty("依赖ID")
    private String dependencyIdsStr;
    
    // 解析后的依赖ID列表
    private List<String> dependencyIds;
    
    // 原始行号
    private Integer rowNumber;
    
    // 计算后的值
    private Object calculatedValue;
    
    // 附加属性
    private Map<String, Object> attributes;
    
    // 处理状态
    private ProcessingStatus processingStatus = ProcessingStatus.PENDING;
    
    // 错误信息
    private String errorMessage;

    public enum ProcessingStatus {
        PENDING, PROCESSING, SUCCESS, FAILED
    }

    // Getters and Setters
    public String getBusinessId() {
        return businessId;
    }

    public void setBusinessId(String businessId) {
        this.businessId = businessId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getDependencyIdsStr() {
        return dependencyIdsStr;
    }

    public void setDependencyIdsStr(String dependencyIdsStr) {
        this.dependencyIdsStr = dependencyIdsStr;
    }

    public List<String> getDependencyIds() {
        return dependencyIds;
    }

    public void setDependencyIds(List<String> dependencyIds) {
        this.dependencyIds = dependencyIds;
    }

    public Integer getRowNumber() {
        return rowNumber;
    }

    public void setRowNumber(Integer rowNumber) {
        this.rowNumber = rowNumber;
    }

    public Object getCalculatedValue() {
        return calculatedValue;
    }

    public void setCalculatedValue(Object calculatedValue) {
        this.calculatedValue = calculatedValue;
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public void setAttributes(Map<String, Object> attributes) {
        this.attributes = attributes;
    }

    public ProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public void setProcessingStatus(ProcessingStatus processingStatus) {
        this.processingStatus = processingStatus;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    @Override
    public String toString() {
        return "DataRecord{" +
                "businessId='" + businessId + '\'' +
                ", type='" + type + '\'' +
                ", content='" + content + '\'' +
                ", dependencyIds=" + dependencyIds +
                ", rowNumber=" + rowNumber +
                ", processingStatus=" + processingStatus +
                '}';
    }
}