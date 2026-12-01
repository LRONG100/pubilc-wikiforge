package com.wikiforge.ingest;

import com.wikiforge.engine.trace.TraceEvent;

import java.util.List;
import java.util.Map;

/**
 * 编译任务的暂存计划视图：给"人"看的 diff 清单。
 * 确认（confirm）之前 wiki 不动；拒绝（reject）则任务作废，零副作用。
 */
public record IngestPlan(
        Long taskId,
        String sourceName,
        String sha256,
        String status,
        boolean reused,
        Map<String, Object> analysis,
        List<PlannedPage> pages,
        Long totalTokens,
        List<TraceEvent> trace,
        String traceText) {

    /** 一页的编译产物 + 相对当前 wiki 的 diff */
    public record PlannedPage(String action, String title, String type, String summary, String content, String diff) {
    }
}
