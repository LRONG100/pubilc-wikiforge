package com.wikiforge.ingest;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 暂存计划（编译产物的"草稿箱"）：
 * 模型通过工具往这里写，**确认之前 wiki 一个字都不动**——这就是"diff 先确认再提交"铁律的实现。
 */
public class CompilePlan {

    /** 一页的编译产物 */
    public record PageEntry(String action, String title, String type, String summary, String content) {
        // @JsonIgnore 必须有：isXxx() 会被 Jackson 当成 "update" 属性的 getter，
        // 序列化多出字段、反序列化时 record 不认识 → 静默炸掉 checkpoint 恢复
        @JsonIgnore
        public boolean isUpdate() {
            return "update".equalsIgnoreCase(action);
        }
    }

    private Map<String, Object> analysis = new LinkedHashMap<>();
    private final List<PageEntry> pages = new ArrayList<>();

    public Map<String, Object> getAnalysis() {
        return analysis;
    }

    public void setAnalysis(Map<String, Object> analysis) {
        this.analysis = analysis;
    }

    public List<PageEntry> getPages() {
        return pages;
    }

    public void addPage(PageEntry entry) {
        pages.add(entry);
    }
}
