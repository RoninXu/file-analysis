package com.ronin.model;

import org.springframework.web.multipart.MultipartFile;

public class ChunkUploadRequest {
    private String uploadId;
    private Integer chunkNumber;
    private Integer totalChunks;
    private Long chunkSize;
    private String fileName;
    private String fileHash;
    private MultipartFile chunk;

    // Getters and Setters
    public String getUploadId() {
        return uploadId;
    }

    public void setUploadId(String uploadId) {
        this.uploadId = uploadId;
    }

    public Integer getChunkNumber() {
        return chunkNumber;
    }

    public void setChunkNumber(Integer chunkNumber) {
        this.chunkNumber = chunkNumber;
    }

    public Integer getTotalChunks() {
        return totalChunks;
    }

    public void setTotalChunks(Integer totalChunks) {
        this.totalChunks = totalChunks;
    }

    public Long getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(Long chunkSize) {
        this.chunkSize = chunkSize;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFileHash() {
        return fileHash;
    }

    public void setFileHash(String fileHash) {
        this.fileHash = fileHash;
    }

    public MultipartFile getChunk() {
        return chunk;
    }

    public void setChunk(MultipartFile chunk) {
        this.chunk = chunk;
    }
}