package com.wikiforge.query.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.engine.tool.Tool;
import com.wikiforge.engine.tool.ToolPermission;
import com.wikiforge.kernel.service.PageDetail;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.query.search.SearchDoc;
import com.wikiforge.query.search.SearchService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 问答的两个"约束工具"——跑在 AgentLoop 上（第三种运行时）：
 * wiki_search 定位 → wiki_read 精读 → 模型基于读过的内容作答并带引用。
 * "只许引用读过的页面"就是靠这组工具约束出来的。
 */
public final class WikiQueryTools {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WikiQueryTools() {
    }

    public static class WikiSearchTool implements Tool {
        private final SearchService searchService;

        public WikiSearchTool(SearchService searchService) {
            this.searchService = searchService;
        }

        @Override
        public String name() {
            return "wiki_search";
        }

        @Override
        public String description() {
            return "按关键词检索知识库页面，返回候选列表（标题/类型/摘要）。定位用，回答前必须再 wiki_read 精读。";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of("query", Map.of("type", "string", "description", "检索关键词")),
                    "required", new String[]{"query"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.READ;
        }

        @Override
        public boolean idempotent() {
            return true;
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            String query = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(argumentsJson == null ? "{}" : argumentsJson)
                    .path("query").asText();
            List<SearchDoc> docs = searchService.search(query, 8);
            List<Map<String, Object>> out = new ArrayList<>();
            for (SearchDoc d : docs) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("title", d.title());
                m.put("type", d.type());
                m.put("summary", d.summary());
                out.add(m);
            }
            return MAPPER.writeValueAsString(Map.of("count", out.size(), "candidates", out));
        }
    }

    public static class WikiReadTool implements Tool {
        private final PageService pageService;

        public WikiReadTool(PageService pageService) {
            this.pageService = pageService;
        }

        @Override
        public String name() {
            return "wiki_read";
        }

        @Override
        public String description() {
            return "按标题读取一个知识页的完整内容（frontmatter + 正文）。回答中引用的页面必须先读过。";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of("title", Map.of("type", "string", "description", "页面标题")),
                    "required", new String[]{"title"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.READ;
        }

        @Override
        public boolean idempotent() {
            return true;
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            String title = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(argumentsJson == null ? "{}" : argumentsJson)
                    .path("title").asText();
            return pageService.list(null).stream()
                    .filter(p -> p.getTitle().equals(title))
                    .findFirst()
                    .map(p -> {
                        PageDetail d = pageService.detail(p.getId());
                        return "title: " + p.getTitle() + "\ntype: " + p.getType()
                                + "\n\n" + p.getContent();
                    })
                    .orElse("{\"error\":\"页面不存在: " + title + "\"}");
        }
    }
}
