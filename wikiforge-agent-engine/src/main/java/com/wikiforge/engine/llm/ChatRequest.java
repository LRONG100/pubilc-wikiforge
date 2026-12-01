package com.wikiforge.engine.llm;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * /chat/completions 的请求体。只有三个字段是必讲的：
 * model（用哪个模型）、messages（聊天记录全量重发）、tools（可选的菜单）。
 * temperature 等采样参数后续需要时再加字段——协议允许省略。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatRequest(String model, List<Message> messages, List<ToolSpec> tools) {
}
