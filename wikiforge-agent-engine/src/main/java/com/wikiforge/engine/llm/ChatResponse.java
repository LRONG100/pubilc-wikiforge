package com.wikiforge.engine.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * /chat/completions 的响应体。
 *
 * 两个字段决定 Agent Loop 的走向：
 * - finish_reason："stop"= 说完了（收工）；"tool_calls"= 要调工具（继续循环）；
 *   "length"= 被截断（要告警）；"content_filter"= 被内容过滤。
 * - usage：本次调用的 token 花销——成本记账从 stage-1 就开始累积。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatResponse(String id, String model, List<Choice> choices, Usage usage) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(int index, Message message, @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(@JsonProperty("prompt_tokens") int promptTokens,
                        @JsonProperty("completion_tokens") int completionTokens,
                        @JsonProperty("total_tokens") int totalTokens) {

        public Usage plus(Usage other) {
            return new Usage(promptTokens + other.promptTokens,
                    completionTokens + other.completionTokens,
                    totalTokens + other.totalTokens);
        }
    }

    public Message firstMessage() {
        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("LLM 响应里没有 choices");
        }
        return choices.get(0).message;
    }

    public String finishReason() {
        return (choices == null || choices.isEmpty()) ? null : choices.get(0).finishReason();
    }

    /** 个别供应商不返回 usage；记账链路不能因 null 断掉 */
    public Usage usageOrZero() {
        return (usage == null) ? new Usage(0, 0, 0) : usage;
    }
}
