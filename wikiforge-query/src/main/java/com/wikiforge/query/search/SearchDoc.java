package com.wikiforge.query.search;

/** ES 文档模型：页面的检索投影 */
public record SearchDoc(Long pageId, String title, String type, String summary, String content) {
}
