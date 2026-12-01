package com.wikiforge.engine.llm;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 模型发出的一次工具调用请求（"点菜单"）。
 *
 * 注意 function.arguments 是**JSON 字符串不是对象**——协议如此，
 * 使用前必须先解析（stage-2 的 Tool 执行器负责）。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ToolCall(String id, String type, FunctionCall function) {

    public record FunctionCall(String name, String arguments) {
    }
}
