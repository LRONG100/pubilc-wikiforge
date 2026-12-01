package com.wikiforge.query;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.engine.llm.ToolCall;
import com.wikiforge.engine.llm.ToolSpec;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 问答链路集成测试：假 LLM 脚本 + 真 MySQL（ES 缺席 → 自动降级 LIKE）。
 * 核心契约：引用 = 回答里的 [[引用]] ∩ 真实读过的页面。
 */
@SpringBootTest(classes = QueryServiceIT.QueryTestApp.class, properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/schema-kernel.sql",
        "wiki.root=target/it-wiki-query"
})
@Testcontainers(disabledWithoutDocker = true)
@Import(QueryServiceIT.FakeConfig.class)
class QueryServiceIT {

    @Container
    @ServiceConnection
    static MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @ComponentScan(basePackages = {"com.wikiforge.kernel", "com.wikiforge.engine", "com.wikiforge.query"},
            excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                    pattern = "com\\.wikiforge\\.query\\.search\\.SearchIndexConsumer"))
    public static class QueryTestApp {
    }

    @Configuration
    static class FakeConfig {
        @Bean
        @Primary
        LlmClient fakeLlm() {
            Queue<ChatResponse> script = new ArrayDeque<>();
            script.add(toolCalls("wiki_search", "{\"query\":\"知识编译\"}"));
            script.add(toolCalls("wiki_read", "{\"title\":\"知识编译\"}"));
            script.add(reply("结论：知识编译产出持久 wiki（[[知识编译]]）。对比综述见 [[RAG 对比]]。"));
            return new LlmClient() {
                @Override
                public ChatResponse chat(List<Message> messages, List<ToolSpec> tools) {
                    ChatResponse r = script.poll();
                    if (r == null) {
                        throw new IllegalStateException("脚本耗尽");
                    }
                    return r;
                }

                @Override
                public String model() {
                    return "fake";
                }
            };
        }
    }

    private static ChatResponse toolCalls(String name, String args) {
        return new ChatResponse("id", "fake", List.of(new ChatResponse.Choice(0,
                Message.assistantToolCalls(null, List.of(new ToolCall("c1", "function",
                        new ToolCall.FunctionCall(name, args)))), "tool_calls")),
                new ChatResponse.Usage(1, 1, 2));
    }

    private static ChatResponse reply(String content) {
        return new ChatResponse("id", "fake", List.of(new ChatResponse.Choice(0,
                Message.assistant(content), "stop")), new ChatResponse.Usage(1, 1, 2));
    }

    @Autowired
    QueryService queryService;

    @Autowired
    PageService pageService;

    @Test
    @DisplayName("引用=回答∩读过：没读过的页面即使被引用也不算数")
    void citation_is_intersection_of_answer_and_read() {
        pageService.create("知识编译", PageType.CONCEPT, "知识编译把资料编译成持久 wiki。", Map.of("summary", "定义"));
        pageService.create("RAG 对比", PageType.SYNTHESIS, "对比见 [[知识编译]]。", Map.of("summary", "对比"));

        QueryService.QueryResponse resp = queryService.ask("知识编译是什么？");

        assertThat(resp.answer()).contains("[[知识编译]]");
        assertThat(resp.readPages()).containsExactly("知识编译");
        // 回答引用了两个页面，但只读过一个 → 引用清单只剩读过的
        assertThat(resp.citedPages()).containsExactly("知识编译");
        assertThat(resp.status()).isEqualTo("COMPLETED");
    }
}
