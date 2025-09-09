package com.ronin.model;

public class UploadProgress {
    private int completedChunks;
    private int totalChunks;
    private double percentage;
    private String status;
    private long uploadedSize;
    private long totalSize;

    public UploadProgress() {}

    public UploadProgress(int completedChunks, int totalChunks) {
        this.completedChunks = completedChunks;
        this.totalChunks = totalChunks;
        this.percentage = totalChunks > 0 ? (double) completedChunks / totalChunks * 100 : 0;
    }

    // Getters and Setters
    public int getCompletedChunks() {
        return completedChunks;
    }

    public void setCompletedChunks(int completedChunks) {
        this.completedChunks = completedChunks;
        updatePercentage();
    }

    public int getTotalChunks() {
        return totalChunks;
    }

    public void setTotalChunks(int totalChunks) {
        this.totalChunks = totalChunks;
        updatePercentage();
    }

    public double getPercentage() {
        return percentage;
    }

    public void setPercentage(double percentage) {
        this.percentage = percentage;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getUploadedSize() {
        return uploadedSize;
    }

    public void setUploadedSize(long uploadedSize) {
        this.uploadedSize = uploadedSize;
    }

    public long getTotalSize() {
        return totalSize;
    }

    public void setTotalSize(long totalSize) {
        this.totalSize = totalSize;
    }

    private void updatePercentage() {
        this.percentage = totalChunks > 0 ? (double) completedChunks / totalChunks * 100 : 0;
    }
}