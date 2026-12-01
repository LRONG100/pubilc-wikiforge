package com.wikiforge.engine.core;

import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmException;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.engine.llm.ToolCall;
import com.wikiforge.engine.tool.Tool;
import com.wikiforge.engine.tool.ToolPermission;
import com.wikiforge.engine.tool.ToolRegistry;
import com.wikiforge.engine.trace.TraceEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AgentLoop 行为契约：9 个场景覆盖每条路径。
 * 这些测试就是"引擎可靠性"的物证——讲 loop，打开这个类比 PPT 管用。
 */
class AgentLoopTest {

    // ---------- 脚本构造辅助 ----------

    private static ChatResponse reply(String content) {
        return new ChatResponse("id-1", "fake", List.of(
                new ChatResponse.Choice(0, Message.assistant(content), "stop")),
                new ChatResponse.Usage(10, 5, 15));
    }

    private static ChatResponse toolCalls(ToolCall... calls) {
        return new ChatResponse("id-2", "fake", List.of(
                new ChatResponse.Choice(0, Message.assistantToolCalls(null, List.of(calls)), "tool_calls")),
                new ChatResponse.Usage(10, 5, 15));
    }

    private static ToolCall call(String id, String name, String args) {
        return new ToolCall(id, "function", new ToolCall.FunctionCall(name, args));
    }

    // ---------- 测试用工具 ----------

    private record EchoTool(String name, String output, ToolPermission permission,
                            boolean fail, boolean idempotent) implements Tool {
        @Override
        public String description() {
            return "echo 工具";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object");
        }

        @Override
        public String execute(String argumentsJson) {
            if (fail) {
                throw new IllegalStateException("工具内部炸了");
            }
            return output;
        }
    }

    private static EchoTool echo() {
        return new EchoTool("echo", "{\"ok\":true}", ToolPermission.READ, false, true);
    }

    private static EchoTool writeTool() {
        return new EchoTool("do_write", "{\"written\":1}", ToolPermission.WRITE_NEEDS_APPROVAL, false, false);
    }

    private static AgentLoop loop(FakeLlmClient llm, ToolRegistry registry, AgentLoopConfig config,
                                  ApprovalHandler handler) {
        return new AgentLoop(llm, registry, config, handler);
    }

    private static ToolRegistry registry(Tool... tools) {
        ToolRegistry r = new ToolRegistry();
        for (Tool t : tools) {
            r.register(t);
        }
        return r;
    }

    private static final AgentRequest REQ = new AgentRequest("system", "查工单 1024 进度，超时就升级");

    // ---------- 9 个场景 ----------

    @Test
    @DisplayName("① 简单问答：一轮 stop 直接完成")
    void plain_answer_completes_in_one_turn() {
        FakeLlmClient llm = new FakeLlmClient().scripted(reply("工单 1024 处理中"));
        AgentResult result = loop(llm, registry(echo()), AgentLoopConfig.defaults(), ApprovalHandler.autoApprove())
                .run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.COMPLETED);
        assertThat(result.answer()).isEqualTo("工单 1024 处理中");
        assertThat(result.iterations()).isEqualTo(1);
        assertThat(result.totalUsage().totalTokens()).isEqualTo(15);
    }

    @Test
    @DisplayName("② 单工具调用：执行→回填→收尾，trace 全程可见")
    void single_tool_call_round_trip() {
        FakeLlmClient llm = new FakeLlmClient()
                .scripted(toolCalls(call("c1", "echo", "{}")), reply("查好了"));
        AgentResult result = loop(llm, registry(echo()), AgentLoopConfig.defaults(), ApprovalHandler.autoApprove())
                .run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.COMPLETED);
        assertThat(result.iterations()).isEqualTo(2);
        // 工具结果以 tool 角色回填，且带上取餐号 c1
        Message toolResult = result.messages().stream()
                .filter(m -> "tool".equals(m.role())).findFirst().orElseThrow();
        assertThat(toolResult.toolCallId()).isEqualTo("c1");
        assertThat(toolResult.content()).contains("ok");
        // trace 有 TOOL_EXEC 且成功
        assertThat(result.trace()).anyMatch(e -> e.type() == TraceEvent.Type.TOOL_EXEC
                && Boolean.TRUE.equals(e.data().get("success")));
        // 累计 token：两轮 15+15
        assertThat(result.totalUsage().totalTokens()).isEqualTo(30);
    }

    @Test
    @DisplayName("③ 两连工具调用（1024 超时升级剧本）：两次点菜按序上菜")
    void escalation_scenario_two_turns() {
        FakeLlmClient llm = new FakeLlmClient()
                .scripted(
                        toolCalls(call("c1", "echo", "{\"step\":\"query\"}")),
                        toolCalls(call("c2", "echo", "{\"step\":\"create\"}")),
                        reply("已升级工单"));
        AgentResult result = loop(llm, registry(echo()), AgentLoopConfig.defaults(), ApprovalHandler.autoApprove())
                .run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.COMPLETED);
        assertThat(result.iterations()).isEqualTo(3);
        List<String> callIds = result.messages().stream()
                .filter(m -> "tool".equals(m.role())).map(Message::toolCallId).toList();
        assertThat(callIds).containsExactly("c1", "c2");
    }

    @Test
    @DisplayName("④ 迭代上限：模型永远想调工具时，循环自己刹车")
    void stops_at_max_iterations() {
        FakeLlmClient llm = new FakeLlmClient()
                .always(toolCalls(call("c1", "echo", "{}")));
        AgentLoopConfig config = new AgentLoopConfig(3, Duration.ofSeconds(60), -1);
        AgentResult result = loop(llm, registry(echo()), config, ApprovalHandler.autoApprove()).run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.MAX_ITERATIONS);
        assertThat(result.iterations()).isEqualTo(3);
    }

    @Test
    @DisplayName("⑤ 工具报错：不炸循环，错误回填给模型自己收场")
    void tool_failure_fed_back_to_model() {
        EchoTool failing = new EchoTool("echo", "", ToolPermission.READ, true, true);
        FakeLlmClient llm = new FakeLlmClient()
                .scripted(toolCalls(call("c1", "echo", "{}")), reply("工具坏了，我直接告诉你答案"));
        AgentResult result = loop(llm, registry(failing), AgentLoopConfig.defaults(), ApprovalHandler.autoApprove())
                .run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.COMPLETED);
        Message toolResult = result.messages().stream()
                .filter(m -> "tool".equals(m.role())).findFirst().orElseThrow();
        assertThat(toolResult.content()).contains("工具执行失败");
        assertThat(result.trace()).anyMatch(e -> e.type() == TraceEvent.Type.TOOL_EXEC
                && Boolean.FALSE.equals(e.data().get("success")));
    }

    @Test
    @DisplayName("⑥ 未知工具：回填错误而不是崩掉")
    void unknown_tool_fed_back_to_model() {
        FakeLlmClient llm = new FakeLlmClient()
                .scripted(toolCalls(call("c1", "no_such_tool", "{}")), reply("我换个办法"));
        AgentResult result = loop(llm, registry(echo()), AgentLoopConfig.defaults(), ApprovalHandler.autoApprove())
                .run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.COMPLETED);
        assertThat(result.messages()).anyMatch(m -> "tool".equals(m.role())
                && m.content() != null && m.content().contains("未知工具"));
    }

    @Test
    @DisplayName("⑦ 权限门：写操作被拒时根本不执行，trace 记 TOOL_DENIED")
    void write_denied_by_approval_gate() {
        FakeLlmClient llm = new FakeLlmClient()
                .scripted(toolCalls(call("c1", "do_write", "{}")), reply("已告知用户需要确认"));
        AgentResult result = loop(llm, registry(writeTool()), AgentLoopConfig.defaults(),
                ApprovalHandler.denyWrites()).run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.COMPLETED);
        assertThat(result.trace()).anyMatch(e -> e.type() == TraceEvent.Type.TOOL_DENIED);
        assertThat(result.messages()).anyMatch(m -> "tool".equals(m.role())
                && m.content() != null && m.content().contains("需要人工确认"));
    }

    @Test
    @DisplayName("⑧ token 预算：超预算立刻停，不烧钱")
    void stops_when_budget_exceeded() {
        FakeLlmClient llm = new FakeLlmClient()
                .scripted(toolCalls(call("c1", "echo", "{}")), reply("不会再问了"));
        AgentLoopConfig config = new AgentLoopConfig(8, Duration.ofSeconds(60), 10);
        AgentResult result = loop(llm, registry(echo()), config, ApprovalHandler.autoApprove()).run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.BUDGET_EXCEEDED);
        // 第一轮 15 token > 预算 10 → 第二轮开头刹车，只跑了一轮
        assertThat(result.iterations()).isEqualTo(1);
    }

    @Test
    @DisplayName("⑨ LLM 调用失败：FAILED + 原因，不抛异常出去")
    void llm_failure_returns_failed_status() {
        FakeLlmClient llm = new FakeLlmClient() {
            @Override
            public ChatResponse chat(List<Message> messages, List<com.wikiforge.engine.llm.ToolSpec> tools) {
                throw new LlmException("鉴权失败：请检查 LLM_API_KEY");
            }
        };
        AgentResult result = loop(llm, registry(echo()), AgentLoopConfig.defaults(), ApprovalHandler.autoApprove())
                .run(REQ);

        assertThat(result.status()).isEqualTo(AgentStatus.FAILED);
        assertThat(result.answer()).contains("LLM_API_KEY");
    }
}
