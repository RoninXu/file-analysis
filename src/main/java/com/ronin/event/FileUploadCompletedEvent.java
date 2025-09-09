package com.ronin.event;

import com.ronin.model.FileUploadRecord;
import org.springframework.context.ApplicationEvent;

/**
 * 文件上传完成事件
 * 当文件所有分片上传完成并合并后触发此事件
 */
public class FileUploadCompletedEvent extends ApplicationEvent {

    private final String uploadId;
    private final FileUploadRecord fileRecord;
    private final long timestamp;

    public FileUploadCompletedEvent(Object source, String uploadId, FileUploadRecord fileRecord) {
        super(source);
        this.uploadId = uploadId;
        this.fileRecord = fileRecord;
        this.timestamp = System.currentTimeMillis();
    }

    public String getUploadId() {
        return uploadId;
    }

    public FileUploadRecord getFileRecord() {
        return fileRecord;
    }

    public long getEventTimestamp() {
        return timestamp;
    }

    @Override
    public String toString() {
        return String.format("FileUploadCompletedEvent{uploadId='%s', fileName='%s', fileSize=%d, timestamp=%d}", 
                           uploadId, 
                           fileRecord != null ? fileRecord.getFileName() : "unknown",
                           fileRecord != null ? fileRecord.getFileSize() : 0,
                           timestamp);
    }
}