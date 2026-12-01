package com.wikiforge.engine.trace;

/**
 * trace 落点抽象：现在内存版，stage-5 换成落库版，AgentLoop 一行不改。
 * （依赖倒置：引擎只依赖接口，不关心 trace 去哪）
 */
public interface TraceRecorder {

    void record(TraceEvent event);
}
