package com.wikiforge.engine.llm;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 聊天消息（OpenAI 兼容协议）——请求和响应共用这一个结构。
 *
 * 四种角色：
 * - system    ：岗位说明书（由 Skill 提供，stage-2 起是重头戏）
 * - user      ：用户输入
 * - assistant ：模型输出；要么带 content，要么带 tool_calls（点菜）
 * - tool      ：工具执行结果回填，必须带 tool_call_id（取餐号）
 *
 * 字段命名注意：协议是 snake_case（tool_calls / tool_call_id），
 * Java 习惯 camelCase——靠 @JsonProperty 翻译。改名前先看契约测试（MessageJsonTest）。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Message(
        String role,
        String content,
        @JsonProperty("tool_calls") List<ToolCall> toolCalls,
        @JsonProperty("tool_call_id") String toolCallId) {

    /** record 的紧凑构造器：所有构造路径都过这一遍校验 */
    public Message {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("message.role 不能为空");
        }
    }

    public static Message system(String content) {
        return new Message("system", content, null, null);
    }

    public static Message user(String content) {
        return new Message("user", content, null, null);
    }

    /** 纯文本回复 */
    public static Message assistant(String content) {
        return new Message("assistant", content, null, null);
    }

    /** 模型"点菜"：要求调用工具（content 可为 null） */
    public static Message assistantToolCalls(String content, List<ToolCall> toolCalls) {
        return new Message("assistant", content, toolCalls, null);
    }

    /** 工具"上菜"：执行结果回填，tool_call_id 对上取餐号 */
    public static Message toolResult(String toolCallId, String content) {
        return new Message("tool", content, null, toolCallId);
    }
}
