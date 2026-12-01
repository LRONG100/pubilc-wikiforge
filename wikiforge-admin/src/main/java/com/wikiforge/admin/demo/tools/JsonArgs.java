package com.wikiforge.admin.demo.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 工具参数解析小工具（demo 用）。
 * 记住教训：模型给的 arguments 是**不可信输入**——必须校验、必须兜住坏 JSON。
 */
public final class JsonArgs {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonArgs() {
    }

    public static String require(String json, String field) {
        JsonNode node = parse(json);
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("缺少参数: " + field);
        }
        return value.asText();
    }

    public static String optional(String json, String field, String defaultValue) {
        JsonNode value = parse(json).path(field);
        return (value.isMissingNode() || value.isNull()) ? defaultValue : value.asText();
    }

    private static JsonNode parse(String json) {
        try {
            JsonNode node = MAPPER.readTree((json == null || json.isBlank()) ? "{}" : json);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("参数必须是 JSON 对象: " + json);
            }
            return node;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("参数不是合法 JSON: " + json, e);
        }
    }
}
