package com.wikiforge.engine.core;

/**
 * 一次 Agent 运行的结局。工程上的诚实原则：
 * "没完成"必须能说清是哪种没完成——排查全靠这个区分。
 */
public enum AgentStatus {
    COMPLETED,        // 模型给出最终回答（finish_reason=stop）
    TRUNCATED,        // 回答被 token 上限截断（finish_reason=length），内容可能不完整
    MAX_ITERATIONS,   // 到达迭代上限，宁可停下也不让循环失控
    TIMEOUT,          // 超过总时长预算
    BUDGET_EXCEEDED,  // 超过 token 成本预算
    FAILED            // LLM 调用失败（网络/鉴权等），带原因
}
