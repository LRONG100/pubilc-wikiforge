package com.wikiforge.kernel.model;

import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * wiki_page 表实体（MySQL 镜像）。
 * 记住双真相纪律：markdown 文件是真相源，这张表是**可重建的镜像**——
 * 镜像坏了能从文件重建，文件坏了没救，所以写路径永远先写文件。
 */
@TableName("wiki_page")
public class PageDO {

    private Long id;
    private String title;
    private String type;
    private String content;
    private String frontmatterJson;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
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

    public String getFrontmatterJson() {
        return frontmatterJson;
    }

    public void setFrontmatterJson(String frontmatterJson) {
        this.frontmatterJson = frontmatterJson;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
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
