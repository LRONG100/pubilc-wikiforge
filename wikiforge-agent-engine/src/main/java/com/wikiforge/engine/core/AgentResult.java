package com.wikiforge.engine.core;

import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.engine.trace.TraceEvent;

import java.util.List;

/**
 * 一次 Agent 运行的完整产物——回答、结局、花销、黑匣子、全过程消息。
 * messages 全量保留：排查看它，stage-5 的断点续跑也靠它。
 */
public record AgentResult(
        AgentStatus status,
        String answer,
        String finishReason,
        int iterations,
        ChatResponse.Usage totalUsage,
        List<TraceEvent> trace,
        List<Message> messages) {

    public boolean completed() {
        return status == AgentStatus.COMPLETED;
    }
}
