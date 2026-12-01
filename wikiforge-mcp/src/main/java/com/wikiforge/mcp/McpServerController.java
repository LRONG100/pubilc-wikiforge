package com.wikiforge.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.query.search.SearchDoc;
import com.wikiforge.query.search.SearchService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * MCP 服务端（手写协议层）★——让外部 Agent（Claude Code / 项目 A）也能查你的知识库。
 *
 * MCP 的 tools 子集 = JSON-RPC 2.0 + 三个约定方法：
 *   initialize       → 握手（协议版本/能力声明）
 *   tools/list       → 工具清单（名字/描述/参数 JSON Schema）
 *   tools/call       → 调用工具（返回 text content）
 *
 * 为什么手写不用 SDK：协议层就 150 行，讲得清每个字段；
 * "用协议不用框架"——这也正是本项目自研 Agent 引擎的同一主张。
 * 客户端接入：HTTP POST /mcp（带 Bearer token），Streamable-HTTP 风格（单次请求即响应）。
 */
@RestController
@RequestMapping("/mcp")
public class McpServerController {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PROTOCOL_VERSION = "2025-03-26";

    private final SearchService searchService;
    private final PageService pageService;

    public McpServerController(SearchService searchService, PageService pageService) {
        this.searchService = searchService;
        this.pageService = pageService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ObjectNode handle(@RequestBody JsonNode request) {
        String method = request.path("method").asText();
        JsonNode id = request.path("id");
        try {
            return switch (method) {
                case "initialize" -> result(id, initialize());
                case "tools/list" -> result(id, toolsList());
                case "tools/call" -> result(id, toolsCall(request.path("params")));
                case "notifications/initialized" -> null; // 通知无响应
                default -> error(id, -32601, "方法不存在: " + method);
            };
        } catch (IllegalArgumentException e) {
            return error(id, -32602, e.getMessage());
        } catch (Exception e) {
            return error(id, -32000, "工具执行失败: " + e.getMessage());
        }
    }

    private ObjectNode initialize() {
        ObjectNode caps = MAPPER.createObjectNode();
        caps.putObject("tools");
        ObjectNode info = MAPPER.createObjectNode();
        info.put("name", "wikiforge-mcp");
        info.put("version", "0.1.0");
        ObjectNode out = MAPPER.createObjectNode();
        out.put("protocolVersion", PROTOCOL_VERSION);
        out.set("capabilities", caps);
        out.set("serverInfo", info);
        return out;
    }

    private ObjectNode toolsList() {
        ArrayNode tools = MAPPER.createArrayNode();
        tools.add(tool("wiki_search",
                "按关键词检索知识库页面，返回候选列表（标题/类型/摘要）",
                MapNode().put("query", "检索关键词")));
        tools.add(tool("get_page",
                "按标题读取知识页完整内容",
                MapNode().put("title", "页面标题")));
        ObjectNode out = MAPPER.createObjectNode();
        out.set("tools", tools);
        return out;
    }

    private ObjectNode toolsCall(JsonNode params) {
        String name = params.path("name").asText();
        JsonNode args = params.path("arguments");
        String text = switch (name) {
            case "wiki_search" -> {
                String query = required(args, "query");
                StringBuilder sb = new StringBuilder();
                for (SearchDoc d : searchService.search(query, 8)) {
                    sb.append("- ").append(d.title()).append("（").append(d.type()).append("）：")
                            .append(d.summary()).append('\n');
                }
                yield sb.length() == 0 ? "（无命中）" : sb.toString();
            }
            case "get_page" -> {
                String title = required(args, "title");
                yield pageService.list(null).stream()
                        .filter(p -> p.getTitle().equals(title))
                        .findFirst()
                        .map(p -> "title: " + p.getTitle() + "\ntype: " + p.getType()
                                + "\n\n" + p.getContent())
                        .orElse("（页面不存在: " + title + "）");
            }
            default -> throw new IllegalArgumentException("未知工具: " + name);
        };
        ObjectNode content = MAPPER.createObjectNode();
        content.put("type", "text");
        content.put("text", text);
        ObjectNode out = MAPPER.createObjectNode();
        ArrayNode arr = MAPPER.createArrayNode();
        arr.add(content);
        out.set("content", arr);
        out.put("isError", false);
        return out;
    }

    // ---------- JSON-RPC 信封 ----------

    private ObjectNode result(JsonNode id, ObjectNode payload) {
        ObjectNode env = MAPPER.createObjectNode();
        env.put("jsonrpc", "2.0");
        env.set("id", id);
        env.set("result", payload);
        return env;
    }

    private ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode env = MAPPER.createObjectNode();
        env.put("jsonrpc", "2.0");
        env.set("id", id);
        ObjectNode err = MAPPER.createObjectNode();
        err.put("code", code);
        err.put("message", message);
        env.set("error", err);
        return env;
    }

    private static ObjectNode tool(String name, String desc, ObjectNode props) {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.set("properties", props);
        ArrayNode required = MAPPER.createArrayNode();
        props.fieldNames().forEachRemaining(required::add);
        schema.set("required", required);
        ObjectNode t = MAPPER.createObjectNode();
        t.put("name", name);
        t.put("description", desc);
        t.set("inputSchema", schema);
        return t;
    }

    /** properties 构造辅助：k=v 交替 */
    private static ObjectNode MapNode(String... kv) {
        ObjectNode n = new ObjectMapper().createObjectNode();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            n.put(kv[i], kv[i + 1]);
        }
        return n;
    }

    private static String required(JsonNode args, String field) {
        String v = args.path(field).asText("");
        if (v.isBlank()) {
            throw new IllegalArgumentException("缺少参数: " + field);
        }
        return v;
    }
}
