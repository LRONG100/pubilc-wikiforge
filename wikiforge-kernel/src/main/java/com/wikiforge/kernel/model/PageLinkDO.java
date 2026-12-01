package com.wikiforge.kernel.model;

import com.baomidou.mybatisplus.annotation.TableName;

/**
 * page_link 表实体：[[双链]] 的反向索引。
 * 注意 to_title 是**标题字符串**而不是 page_id——目标页可能还不存在，
 * 这不是错误而是信号（lint 阶段靠它找"该建未建的页"和死链）。
 */
@TableName("page_link")
public class PageLinkDO {

    private Long id;
    private Long fromId;
    private String toTitle;

    public PageLinkDO() {
    }

    public PageLinkDO(Long fromId, String toTitle) {
        this.fromId = fromId;
        this.toTitle = toTitle;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getFromId() {
        return fromId;
    }

    public void setFromId(Long fromId) {
        this.fromId = fromId;
    }

    public String getToTitle() {
        return toTitle;
    }

    public void setToTitle(String toTitle) {
        this.toTitle = toTitle;
    }
}
