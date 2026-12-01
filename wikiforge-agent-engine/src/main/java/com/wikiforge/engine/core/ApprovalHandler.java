package com.wikiforge.engine.core;

import com.wikiforge.engine.llm.ToolCall;
import com.wikiforge.engine.tool.Tool;
import com.wikiforge.engine.tool.ToolPermission;

/**
 * 人工确认门（human-in-the-loop 的接缝）。
 * 引擎对 WRITE_NEEDS_APPROVAL 的工具强制走这里——不通过就不执行。
 * 现在给两个内置实现；stage-7 接审核 UI 后，浏览器里点"同意"才返回 true。
 */
@FunctionalInterface
public interface ApprovalHandler {

    boolean approve(ToolCall call, Tool tool);

    /** 演示/自动化场景：全放行（写操作仍然会进 trace，可审计） */
    static ApprovalHandler autoApprove() {
        return (call, tool) -> true;
    }

    /** 演示权限门：只放行读操作 */
    static ApprovalHandler denyWrites() {
        return (call, tool) -> tool.permission() != ToolPermission.WRITE_NEEDS_APPROVAL;
    }
}
