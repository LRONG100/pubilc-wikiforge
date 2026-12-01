package com.wikiforge.engine.llm;

import java.util.List;

/**
 * LLM 客户端抽象：引擎只依赖这个接口。
 * 换供应商 / 换 mock / 换测试桩，都不许动引擎代码——这是 stage-2 AgentLoop 可测的前提。
 */
public interface LlmClient {

    /** 发一轮对话（全量 messages），可带工具菜单 */
    ChatResponse chat(List<Message> messages, List<ToolSpec> tools);

    /** 不带工具菜单的便捷重载 */
    default ChatResponse chat(List<Message> messages) {
        return chat(messages, null);
    }

    /** 当前模型名（trace/记账用） */
    String model();
}
