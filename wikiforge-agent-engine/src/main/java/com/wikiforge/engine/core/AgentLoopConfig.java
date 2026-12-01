package com.wikiforge.engine.core;

import java.time.Duration;

/**
 * 循环的三道刹车——可靠性就长在这些数字上：
 * - maxIterations：最多问模型几次（防"工具循环"失控烧钱）
 * - timeout：整个任务的墙钟时间上限
 * - maxTotalTokens：成本预算，超了就停（-1 表示不限）
 */
public record AgentLoopConfig(int maxIterations, Duration timeout, long maxTotalTokens) {

    public AgentLoopConfig {
        if (maxIterations < 1) {
            throw new IllegalArgumentException("maxIterations 必须 >= 1");
        }
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("timeout 必须为正");
        }
    }

    public static AgentLoopConfig defaults() {
        return new AgentLoopConfig(8, Duration.ofSeconds(300), 200_000);
    }
}
