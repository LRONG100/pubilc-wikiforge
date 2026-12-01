package com.wikiforge.engine.trace;

import java.util.List;
import java.util.Map;

/**
 * 把 trace 格式化成人类可读的文本（演示/排查看这个）。
 * 数据永远以结构化事件为准，这份文本只是"视图"。
 */
public final class TraceFormatter {

    private TraceFormatter() {
    }

    public static String toText(List<TraceEvent> events) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (TraceEvent e : events) {
            i++;
            sb.append(String.format("[%02d] %-11s %s%n", i, e.type(), e.summary()));
            Map<String, Object> data = e.data();
            if (e.type() == TraceEvent.Type.TOOL_EXEC && data.containsKey("arguments")) {
                sb.append("      参数: ").append(data.get("arguments")).append('\n');
            }
            if (e.type() == TraceEvent.Type.TOOL_EXEC && data.containsKey("output")) {
                sb.append("      结果: ").append(data.get("output")).append('\n');
            }
            if (e.type() == TraceEvent.Type.LLM_TURN && data.containsKey("usage")) {
                sb.append("      usage: ").append(data.get("usage")).append('\n');
            }
        }
        return sb.toString();
    }
}
