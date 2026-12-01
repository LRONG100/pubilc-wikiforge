package com.wikiforge.engine.core;

import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.engine.llm.ToolSpec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;

/**
 * 假 LLM：按脚本回话，记录收到的每轮消息。
 * 测试 AgentLoop 全靠它——不联网、不花钱、行为完全确定。
 */
class FakeLlmClient implements LlmClient {

    private final Queue<ChatResponse> scripted = new ArrayDeque<>();
    private ChatResponse always;
    private final List<List<Message>> received = new ArrayList<>();

    FakeLlmClient scripted(ChatResponse... responses) {
        Collections.addAll(scripted, responses);
        return this;
    }

    /** 脚本耗尽后永远返回它（模拟"模型一直想调工具"的失控场景） */
    FakeLlmClient always(ChatResponse response) {
        this.always = response;
        return this;
    }

    List<List<Message>> received() {
        return received;
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolSpec> tools) {
        received.add(List.copyOf(messages));
        ChatResponse next = scripted.poll();
        if (next == null) {
            next = always;
        }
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
