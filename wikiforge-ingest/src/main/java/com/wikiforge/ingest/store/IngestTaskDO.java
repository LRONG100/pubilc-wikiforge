package com.wikiforge.ingest.store;

import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** ingest_task 表实体 */
@TableName("ingest_task")
public class IngestTaskDO {

    private Long id;
    private String sourceName;
    private String sha256;
    private String status;
    private String planJson;
    private String sourceMarkdown;
    private Integer retryCount;
    private String lastError;
    private Long totalTokens;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public String getSourceMarkdown() {
        return sourceMarkdown;
    }

    public void setSourceMarkdown(String sourceMarkdown) {
        this.sourceMarkdown = sourceMarkdown;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(Integer retryCount) {
        this.retryCount = retryCount;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getSourceName() {
        return sourceName;
    }

    public void setSourceName(String sourceName) {
        this.sourceName = sourceName;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPlanJson() {
        return planJson;
    }

    public void setPlanJson(String planJson) {
        this.planJson = planJson;
    }

    public Long getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Long totalTokens) {
        this.totalTokens = totalTokens;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
