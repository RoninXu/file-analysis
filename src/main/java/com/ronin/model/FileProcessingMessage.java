package com.ronin.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.Serializable;

/**
 * 文件处理消息
 * 用于Kafka消息队列传递文件处理信息
 */
public class FileProcessingMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("uploadId")
    private String uploadId;

    @JsonProperty("fileName")
    private String fileName;

    @JsonProperty("s3Key")
    private String s3Key;

    @JsonProperty("fileSize")
    private Long fileSize;

    @JsonProperty("totalChunks")
    private Integer totalChunks;

    @JsonProperty("createdTime")
    private Long createdTime;

    @JsonProperty("priority")
    private Integer priority; // 优先级，数字越小优先级越高

    public FileProcessingMessage() {
        this.createdTime = System.currentTimeMillis();
        this.priority = 5; // 默认优先级
    }

    public FileProcessingMessage(String uploadId, String fileName, String s3Key) {
        this();
        this.uploadId = uploadId;
        this.fileName = fileName;
        this.s3Key = s3Key;
    }

    // Getters and Setters
    public String getUploadId() {
        return uploadId;
    }

    public void setUploadId(String uploadId) {
        this.uploadId = uploadId;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getS3Key() {
        return s3Key;
    }

    public void setS3Key(String s3Key) {
        this.s3Key = s3Key;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public Integer getTotalChunks() {
        return totalChunks;
    }

    public void setTotalChunks(Integer totalChunks) {
        this.totalChunks = totalChunks;
    }

    public Long getCreatedTime() {
        return createdTime;
    }

    public void setCreatedTime(Long createdTime) {
        this.createdTime = createdTime;
    }

    public Integer getPriority() {
        return priority;
    }

    public void setPriority(Integer priority) {
        this.priority = priority;
    }

    @Override
    public String toString() {
        return String.format("FileProcessingMessage{uploadId='%s', fileName='%s', s3Key='%s', priority=%d}", 
                           uploadId, fileName, s3Key, priority);
    }
}