package com.wikiforge.engine.llm;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * 工具说明书（"菜单"）——告诉模型有哪些工具、参数长什么样。
 *
 * parameters 是 JSON Schema（object 描述）：type/properties/required。
 * 写得越准，模型调用越对——stage-2 的 Tool 接口会把它从代码注解里自动生成。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ToolSpec(String type, Function function) {

    public record Function(String name, String description, Map<String, Object> parameters) {
    }

    public static ToolSpec ofFunction(String name, String description, Map<String, Object> parameters) {
        return new ToolSpec("function", new Function(name, description, parameters));
    }
}
