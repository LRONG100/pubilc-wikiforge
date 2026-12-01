package com.wikiforge.engine.core;

/**
 * 一次 Agent 运行的输入。
 * systemPrompt 由调用方（Skill）提供——引擎不认识任何业务，
 * 这是"同款引擎跑任务型 A / 编译型 B"的关键：换 prompt 和工具就换人格。
 */
public record AgentRequest(String systemPrompt, String task) {

    public AgentRequest {
        if (task == null || task.isBlank()) {
            throw new IllegalArgumentException("task 不能为空");
        }
    }
}
