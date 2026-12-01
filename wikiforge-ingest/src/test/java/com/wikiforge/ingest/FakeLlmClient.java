package com.wikiforge.ingest;

import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.engine.llm.ToolCall;
import com.wikiforge.engine.llm.ToolSpec;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

/** 假 LLM：按脚本回话（工具调用序列），让流水线测试零网络、行为确定 */
class FakeLlmClient implements LlmClient {

    private final Queue<ChatResponse> scripted = new ArrayDeque<>();

    static ChatResponse toolCalls(String name, String argsJson) {
        ToolCall call = new ToolCall("c" + System.nanoTime(), "function",
                new ToolCall.FunctionCall(name, argsJson));
        return new ChatResponse("id", "fake", List.of(new ChatResponse.Choice(
                0, Message.assistantToolCalls(null, List.of(call)), "tool_calls")),
                new ChatResponse.Usage(10, 5, 15));
    }

    static ChatResponse reply(String content) {
        return new ChatResponse("id", "fake", List.of(new ChatResponse.Choice(
                0, Message.assistant(content), "stop")), new ChatResponse.Usage(10, 5, 15));
    }

    FakeLlmClient scripted(ChatResponse... responses) {
        for (ChatResponse r : responses) {
            scripted.add(r);
        }
        return this;
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolSpec> tools) {
        ChatResponse next = scripted.poll();
        if (next == null) {
            throw new IllegalStateException("脚本耗尽：FakeLlmClient 被多问了一次");
        }
        return next;
    }

    @Override
    public String model() {
        return "fake-model";
    }
}
