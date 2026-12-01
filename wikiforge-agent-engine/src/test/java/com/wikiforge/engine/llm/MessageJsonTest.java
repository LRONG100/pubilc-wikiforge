package com.wikiforge.engine.llm;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 协议契约测试：钉死"Java 字段名 ↔ JSON 字段名"的翻译关系。
 * 协议是 OpenAI 定的（snake_case），谁改字段名谁先改这里的测试。
 */
class MessageJsonTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Test
    @DisplayName("序列化：tool_calls 走 snake_case，null 字段不出现在 JSON 里")
    void serializes_snake_case_and_skips_nulls() throws Exception {
        Message m = Message.assistantToolCalls(null, List.of(
                new ToolCall("call_1", "function", new ToolCall.FunctionCall("query_ticket", "{\"ticket_no\":\"1024\"}"))));

        String json = mapper.writeValueAsString(m);

        assertThat(json).contains("\"tool_calls\"").contains("\"call_1\"");
        assertThat(json).doesNotContain("\"toolCalls\"");      // camelCase 泄漏 = 契约已破
        assertThat(json).doesNotContain("\"tool_call_id\"");   // null 不序列化
        assertThat(json).doesNotContain("\"content\"");
    }

    @Test
    @DisplayName("反序列化：标准 assistant tool_calls 响应片段")
    void deserializes_tool_calls_response() throws Exception {
        String json = """
                {"role":"assistant","content":null,"tool_calls":[
                  {"id":"call_abc","type":"function",
                   "function":{"name":"query_ticket","arguments":"{\\"ticket_no\\":\\"1024\\"}"}}]}
                """;

        Message m = mapper.readValue(json, Message.class);

        assertThat(m.role()).isEqualTo("assistant");
        assertThat(m.toolCalls()).hasSize(1);
        assertThat(m.toolCalls().get(0).id()).isEqualTo("call_abc");
        assertThat(m.toolCalls().get(0).function().name()).isEqualTo("query_ticket");
        assertThat(m.toolCalls().get(0).function().arguments()).contains("1024");
    }

    @Test
    @DisplayName("role 为空的非法消息直接拒绝")
    void rejects_blank_role() {
        assertThatThrownBy(() -> new Message(null, "x", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("role");
    }
}
