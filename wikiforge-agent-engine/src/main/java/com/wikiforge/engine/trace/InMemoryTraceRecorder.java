package com.wikiforge.engine.trace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 内存版 trace 收集器：一次 run 一个实例，结束后随 AgentResult 返回 */
public class InMemoryTraceRecorder implements TraceRecorder {

    private final List<TraceEvent> events = new ArrayList<>();

    @Override
    public void record(TraceEvent event) {
        events.add(event);
    }

    public List<TraceEvent> events() {
        return Collections.unmodifiableList(events);
    }
}
