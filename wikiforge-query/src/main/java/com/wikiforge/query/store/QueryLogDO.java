package com.wikiforge.query.store;

import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** query_log 表实体（问答用量记账） */
@TableName("query_log")
public class QueryLogDO {

    private Long id;
    private String question;
    private String status;
    private Integer citedCount;
    private Long tokens;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getCitedCount() {
        return citedCount;
    }

    public void setCitedCount(Integer citedCount) {
        this.citedCount = citedCount;
    }

    public Long getTokens() {
        return tokens;
    }

    public void setTokens(Long tokens) {
        this.tokens = tokens;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
