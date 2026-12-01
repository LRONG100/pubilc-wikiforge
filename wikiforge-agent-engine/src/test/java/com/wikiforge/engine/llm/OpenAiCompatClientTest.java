package com.wikiforge.engine.llm;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 客户端单元测试：本地起一个"假的 OpenAI 服务器"（MockWebServer，录制回放式）。
 * 请求走真实 HTTP 栈、能断言请求体，但零外网、零 token、毫秒级。
 */
class OpenAiCompatClientTest {

    private static final String PLAIN_RESPONSE = """
            {"id":"chatcmpl-1","model":"test-model",
             "choices":[{"index":0,"message":{"role":"assistant","content":"你好！"},"finish_reason":"stop"}],
             "usage":{"prompt_tokens":12,"completion_tokens":8,"total_tokens":20}}
            """;

    private static final String TOOL_CALL_RESPONSE = """
            {"id":"chatcmpl-2","model":"test-model",
             "choices":[{"index":0,
               "message":{"role":"assistant","content":null,"tool_calls":[
                 {"id":"call_1","type":"function","function":{"name":"query_ticket","arguments":"{\\"ticket_no\\":\\"1024\\"}"}}]},
               "finish_reason":"tool_calls"}],
             "usage":{"prompt_tokens":30,"completion_tokens":15,"total_tokens":45}}
            """;

    private MockWebServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    private OpenAiCompatClient client() {
        LlmProperties props = new LlmProperties(server.url("/v1").toString(), "test-key", "test-model");
        return new OpenAiCompatClient(WebClient.builder().build(), props);
    }

    private void enqueue(int status, String body) {
        server.enqueue(new MockResponse()
                .setResponseCode(status)
                .setHeader("Content-Type", "application/json")
                .setBody(body));
    }

    @Test
    @DisplayName("普通回复：解析 content / finish_reason / usage 三项")
    void parses_plain_reply_and_usage() {
        enqueue(200, PLAIN_RESPONSE);

        ChatResponse resp = client().chat(List.of(Message.user("hi")));

        assertThat(resp.firstMessage().content()).isEqualTo("你好！");
        assertThat(resp.finishReason()).isEqualTo("stop");
        assertThat(resp.usageOrZero().promptTokens()).isEqualTo(12);
        assertThat(resp.usageOrZero().completionTokens()).isEqualTo(8);
        assertThat(resp.usageOrZero().totalTokens()).isEqualTo(20);
    }

    @Test
    @DisplayName("工具调用回复：解析 tool_calls，finish_reason=tool_calls")
    void parses_tool_calls() {
        enqueue(200, TOOL_CALL_RESPONSE);

        ChatResponse resp = client().chat(List.of(Message.user("查工单 1024")));

        assertThat(resp.finishReason()).isEqualTo("tool_calls");
        List<ToolCall> calls = resp.firstMessage().toolCalls();
        assertThat(calls).hasSize(1);
        assertThat(calls.get(0).id()).isEqualTo("call_1");
        assertThat(calls.get(0).function().name()).isEqualTo("query_ticket");
        assertThat(calls.get(0).function().arguments()).contains("1024");
    }

    @Test
    @DisplayName("请求体契约：路径/鉴权头/model/messages/tools 全对")
    void request_follows_contract() throws InterruptedException {
        enqueue(200, PLAIN_RESPONSE);

        ToolSpec spec = ToolSpec.ofFunction("get_time", "取当前时间", Map.of("type", "object"));
        client().chat(List.of(Message.user("hi")), List.of(spec));

        RecordedRequest recorded = server.takeRequest();
        assertThat(recorded.getPath()).isEqualTo("/v1/chat/completions");
        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer test-key");

        String body = recorded.getBody().readUtf8();
        assertThat(body).contains("\"model\":\"test-model\"");
        assertThat(body).contains("\"messages\"");
        assertThat(body).contains("\"tools\"");
        assertThat(body).contains("\"type\":\"function\"");
        assertThat(body).contains("\"function\":{\"name\":\"get_time\"");
    }

    @Test
    @DisplayName("401 时抛可读异常：提示查 KEY 并附服务端原文")
    void maps_401_to_readable_error() {
        enqueue(401, "{\"error\":{\"message\":\"Invalid API key\"}}");

        assertThatThrownBy(() -> client().chat(List.of(Message.user("hi"))))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("LLM_API_KEY")
                .hasMessageContaining("Invalid API key");
    }

    @Test
    @DisplayName("未配置 base-url 时给出清晰指引，且不发任何请求")
    void fails_loudly_when_unconfigured() {
        LlmProperties blank = new LlmProperties("", "", "");
        OpenAiCompatClient client = new OpenAiCompatClient(WebClient.builder().build(), blank);

        assertThatThrownBy(() -> client.chat(List.of(Message.user("hi"))))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("LLM_BASE_URL");
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    @DisplayName("空 messages 直接拒绝")
    void rejects_empty_messages() {
        assertThatThrownBy(() -> client().chat(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
