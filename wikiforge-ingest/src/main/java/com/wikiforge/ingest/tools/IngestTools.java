package com.wikiforge.ingest.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.ingest.CompilePlan;
import com.wikiforge.engine.tool.Tool;
import com.wikiforge.engine.tool.ToolPermission;

import java.util.Map;

/**
 * 编译流水线的两个"约束工具"——跑在 AgentLoop 上：
 * submit_analysis 强制"先想后写"，write_page 把产出收进暂存计划（不动 wiki）。
 * 这就是"同一套 loop，换工具和 Skill 就换运行时"的物证。
 */
public final class IngestTools {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private IngestTools() {
    }

    /** ① 提交分析（必须第一步调用） */
    public static class SubmitAnalysisTool implements Tool {
        private final CompilePlan plan;
        private final Runnable onUpdate;

        public SubmitAnalysisTool(CompilePlan plan) {
            this(plan, () -> {
            });
        }

        /** onUpdate：每次工具产出后触发（用作 checkpoint 落盘钩子） */
        public SubmitAnalysisTool(CompilePlan plan, Runnable onUpdate) {
            this.plan = plan;
            this.onUpdate = onUpdate;
        }

        @Override
        public String name() {
            return "submit_analysis";
        }

        @Override
        public String description() {
            return "提交你对源资料的分析（要点/实体/概念/疑似矛盾/页面计划）。必须在写任何页面之前先调用它。";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of(
                            "summary", Map.of("type", "string", "description", "一句话核心摘要"),
                            "entities", Map.of("type", "array", "description", "涉及的实体名列表"),
                            "concepts", Map.of("type", "array", "description", "涉及的概念/方法名列表"),
                            "suspected_conflicts", Map.of("type", "array", "description", "与现有 wiki 结论疑似矛盾之处"),
                            "page_plan", Map.of("type", "array", "description", "计划生成的页面 [{title,type,outline}]")),
                    "required", new String[]{"summary", "page_plan"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.READ; // 只写"草稿箱"，不碰 wiki
        }

        @Override
        public boolean idempotent() {
            return true;
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            JsonNode node = MAPPER.readTree(argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson);
            plan.setAnalysis(MAPPER.convertValue(node, Map.class));
            onUpdate.run(); // checkpoint
            return "{\"ok\":true,\"note\":\"分析已记录，现在开始逐页调用 write_page\"}";
        }
    }

    /** ② 提交一页（收进暂存计划） */
    public static class WritePageTool implements Tool {
        private final CompilePlan plan;
        private final Runnable onUpdate;

        public WritePageTool(CompilePlan plan) {
            this(plan, () -> {
            });
        }

        public WritePageTool(CompilePlan plan, Runnable onUpdate) {
            this.plan = plan;
            this.onUpdate = onUpdate;
        }

        @Override
        public String name() {
            return "write_page";
        }

        @Override
        public String description() {
            return "生成或更新一个知识页（收进暂存计划，确认后才发布）。action=update 时 content 必须是完整新内容。";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of(
                            "title", Map.of("type", "string", "description", "页面标题（全局唯一）"),
                            "type", Map.of("type", "string", "description", "SOURCE/ENTITY/CONCEPT/SYNTHESIS"),
                            "summary", Map.of("type", "string", "description", "一句话摘要（进 index）"),
                            "content", Map.of("type", "string", "description", "完整 markdown 正文"),
                            "action", Map.of("type", "string", "description", "create 或 update")),
                    "required", new String[]{"title", "type", "content", "action"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.READ; // 草稿箱
        }

        @Override
        public boolean idempotent() {
            return true;
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            JsonNode n = MAPPER.readTree(argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson);
            String title = require(n, "title");
            String type = require(n, "type");
            String action = require(n, "action");
            String content = require(n, "content");
            String summary = n.path("summary").isTextual() ? n.path("summary").asText() : "";
            plan.addPage(new CompilePlan.PageEntry(action, title, type, summary, content));
            onUpdate.run(); // checkpoint：每页落盘，进程被杀也能续
            return "{\"ok\":true,\"pages_staged\":" + plan.getPages().size() + "}";
        }

        private static String require(JsonNode n, String field) {
            JsonNode v = n.path(field);
            if (!v.isTextual() || v.asText().isBlank()) {
                throw new IllegalArgumentException("缺少参数: " + field);
            }
            return v.asText();
        }
    }
}
