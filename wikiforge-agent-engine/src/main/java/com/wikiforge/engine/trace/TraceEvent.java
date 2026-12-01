package com.wikiforge.engine.trace;

import java.time.Instant;
import java.util.Map;

/**
 * 结构化 trace 事件——Agent 每一步的"黑匣子"。
 * mini-agent 靠 System.out.printf；这里改为结构化事件：
 * 控制台可格式化打印、可落库（stage-5）、前端可画时间线（stage-7）。
 */
public record TraceEvent(Instant at, Type type, String summary, Map<String, Object> data) {

    public enum Type {
        RUN_START,   // 任务开始
        LLM_TURN,    // 一轮模型决策（含 finish_reason / usage）
        TOOL_EXEC,   // 工具执行（成功或失败，data.success 区分）
        TOOL_DENIED, // 权限门拒绝
        RUN_END      // 任务结束（data.status 区分结局）
    }

    public TraceEvent(Type type, String summary, Map<String, Object> data) {
        this(Instant.now(), type, summary, data == null ? Map.of() : data);
    }
}
