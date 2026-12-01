package com.wikiforge.ingest.normalize;

import java.util.Map;

/**
 * 归一化产物：任何格式的资料进来，出去都是 markdown + 元数据。
 * 编译环节（LLM）永远只吃 markdown——格式解析与知识编译解耦。
 */
public record NormalizedDoc(String title, String markdown, String sourceName, Map<String, Object> metadata) {

    public NormalizedDoc {
        if (markdown == null) {
            markdown = "";
        }
        if (metadata == null) {
            metadata = Map.of();
        }
    }
}
