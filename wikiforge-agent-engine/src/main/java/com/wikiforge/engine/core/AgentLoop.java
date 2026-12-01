package com.wikiforge.engine.core;

import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.llm.LlmException;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.engine.llm.ToolCall;
import com.wikiforge.engine.tool.Tool;
import com.wikiforge.engine.tool.ToolPermission;
import com.wikiforge.engine.tool.ToolRegistry;
import com.wikiforge.engine.trace.InMemoryTraceRecorder;
import com.wikiforge.engine.trace.TraceEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent Loop ★——"问模型 → 解析 finish_reason → 执行工具 → 回填 → 再问"的 while 循环。
 *
 * 相对 mini-agent 版的升级（全表见 docs/stage-2-讲解.md）：
 * 1. 结构化 trace（黑匣子）取代 System.out.printf
 * 2. 权限门：WRITE_NEEDS_APPROVAL 工具强制过 ApprovalHandler（引擎拦截，不是工具自觉）
 * 3. 三道刹车：迭代上限 / 墙钟超时 / token 成本预算
 * 4. finish_reason 四态处理（stop/tool_calls/length/content_filter），并防御供应商不规范
 * 5. 工具报错/未知工具不炸循环：错误回填给模型，让它自己改口或收尾
 * 6. 返回 AgentResult（结局 + 花销 + trace + 全量消息），不再只返回一句话
 */
public class AgentLoop {

    private static final int OUTPUT_EXCERPT = 300;

    private final LlmClient llm;
    private final ToolRegistry registry;
    private final AgentLoopConfig config;
    private final ApprovalHandler approvalHandler;

    public AgentLoop(LlmClient llm, ToolRegistry registry,
                     AgentLoopConfig config, ApprovalHandler approvalHandler) {
        this.llm = llm;
        this.registry = registry;
        this.config = config;
        this.approvalHandler = approvalHandler;
    }

    public AgentResult run(AgentRequest request) {
        InMemoryTraceRecorder trace = new InMemoryTraceRecorder();
        List<Message> messages = new ArrayList<>();
        messages.add(Message.system(request.systemPrompt()));
        messages.add(Message.user(request.task()));

        ChatResponse.Usage totalUsage = new ChatResponse.Usage(0, 0, 0);
        Instant deadline = Instant.now().plus(config.timeout());

        trace.record(new TraceEvent(TraceEvent.Type.RUN_START,
                "任务开始: " + truncate(request.task(), 100),
                Map.of("tools", registry.names(), "maxIterations", config.maxIterations())));

        for (int iter = 1; iter <= config.maxIterations(); iter++) {
            // 刹车①：墙钟时间
            if (Instant.now().isAfter(deadline)) {
                return end(trace, messages, AgentStatus.TIMEOUT, "超过时间预算 " + config.timeout(),
                        null, iter - 1, totalUsage);
            }
            // 刹车②：token 成本
            if (config.maxTotalTokens() > 0 && totalUsage.totalTokens() >= config.maxTotalTokens()) {
                return end(trace, messages, AgentStatus.BUDGET_EXCEEDED,
                        "超过 token 预算 " + config.maxTotalTokens(), null, iter - 1, totalUsage);
            }

            // ① 模型决策
            ChatResponse response;
            try {
                response = llm.chat(messages, registry.specs());
            } catch (LlmException e) {
                trace.record(new TraceEvent(TraceEvent.Type.LLM_TURN,
                        "第 " + iter + " 轮调用失败: " + e.getMessage(), Map.of("iteration", iter)));
                return end(trace, messages, AgentStatus.FAILED, e.getMessage(), null, iter - 1, totalUsage);
            }
            totalUsage = totalUsage.plus(response.usageOrZero());

            Message assistant = response.firstMessage();
            messages.add(assistant); // 协议要求：模型输出（含 tool_calls）必须原样进历史
            String finishReason = response.finishReason();

            Map<String, Object> turnData = new LinkedHashMap<>();
            turnData.put("iteration", iter);
            turnData.put("finishReason", finishReason);
            turnData.put("usage", response.usageOrZero());
            trace.record(new TraceEvent(TraceEvent.Type.LLM_TURN,
                    "第 " + iter + " 轮: " + (hasToolCalls(assistant)
                            ? "要调 " + assistant.toolCalls().size() + " 个工具"
                            : "给出回答(" + truncate(String.valueOf(assistant.content()), 60) + ")"),
                    turnData));

            // ② 终止判断：有 tool_calls 就干活，没有就收尾
            if (!hasToolCalls(assistant)) {
                if ("length".equals(finishReason)) {
                    return end(trace, messages, AgentStatus.TRUNCATED,
                            "回答被截断（token 上限）", finishReason, iter, totalUsage);
                }
                if ("content_filter".equals(finishReason)) {
                    return end(trace, messages, AgentStatus.FAILED,
                            "输出被内容过滤拦截", finishReason, iter, totalUsage);
                }
                return end(trace, messages, AgentStatus.COMPLETED,
                        assistant.content(), finishReason, iter, totalUsage);
            }

            // ③④ 执行工具 + 结果回填（含权限门）
            for (ToolCall call : assistant.toolCalls()) {
                executeOneTool(trace, messages, call);
            }
        }

        // 刹车③：迭代上限——宁可停下，也不让循环失控
        return end(trace, messages, AgentStatus.MAX_ITERATIONS,
                "达到最大迭代数 " + config.maxIterations() + "，任务中止（查 trace 排查原因）",
                null, config.maxIterations(), totalUsage);
    }

    /** 执行单个工具调用：权限门 → 执行 → 错误兜底 → 回填消息 + trace */
    private void executeOneTool(InMemoryTraceRecorder trace, List<Message> messages, ToolCall call) {
        String toolName = call.function() == null ? "(空)" : call.function().name();
        String argsJson = call.function() == null ? "{}" : call.function().arguments();
        Tool tool = registry.find(toolName).orElse(null);

        String output;
        if (tool == null) {
            output = "{\"error\":\"未知工具：" + toolName + "\"}";
            recordToolExec(trace, call, toolName, argsJson, output, false, 0);
        } else if (tool.permission() == ToolPermission.WRITE_NEEDS_APPROVAL
                && !approvalHandler.approve(call, tool)) {
            // 权限门：不通过就根本不执行（区别于"执行了再提示确认"）
            output = "{\"denied\":\"写操作 " + toolName + " 需要人工确认，已拒绝执行\"}";
            trace.record(new TraceEvent(TraceEvent.Type.TOOL_DENIED,
                    "拒绝写操作: " + toolName, Map.of("tool", toolName, "arguments", truncate(argsJson, OUTPUT_EXCERPT))));
        } else {
            long start = System.nanoTime();
            try {
                output = tool.execute(argsJson == null ? "{}" : argsJson);
                long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                recordToolExec(trace, call, toolName, argsJson, output, true, elapsedMs);
            } catch (Exception e) {
                long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                // 工具炸了不炸循环：把错误回填给模型，它可以换参数重试或如实告知用户
                output = "{\"error\":\"工具执行失败：" + e.getMessage() + "\"}";
                recordToolExec(trace, call, toolName, argsJson, output, false, elapsedMs);
            }
        }
        messages.add(Message.toolResult(call.id(), output));
    }

    private void recordToolExec(InMemoryTraceRecorder trace, ToolCall call, String toolName,
                                String argsJson, String output, boolean success, long elapsedMs) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tool", toolName);
        data.put("callId", call.id());
        data.put("arguments", truncate(String.valueOf(argsJson), OUTPUT_EXCERPT));
        data.put("output", truncate(String.valueOf(output), OUTPUT_EXCERPT));
        data.put("success", success);
        data.put("elapsedMs", elapsedMs);
        trace.record(new TraceEvent(TraceEvent.Type.TOOL_EXEC,
                (success ? "执行 " : "失败 ") + toolName + " (" + elapsedMs + "ms)", data));
    }

    private AgentResult end(InMemoryTraceRecorder trace, List<Message> messages,
                            AgentStatus status, String answer, String finishReason,
                            int iterations, ChatResponse.Usage totalUsage) {
        trace.record(new TraceEvent(TraceEvent.Type.RUN_END,
                "结束: " + status + " 共 " + iterations + " 轮 token=" + totalUsage.totalTokens(),
                Map.of("status", status.name(), "iterations", iterations)));
        return new AgentResult(status, answer, finishReason, iterations,
                totalUsage, trace.events(), List.copyOf(messages));
    }

    private static boolean hasToolCalls(Message assistant) {
        return assistant.toolCalls() != null && !assistant.toolCalls().isEmpty();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "(null)";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
