package com.wikiforge.engine.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实 KEY 集成测试：验证"协议客户端 ↔ 真实供应商"这条链（会花一点点 token）。
 * 没配环境变量时整个类跳过（mvn test 里显示 skipped）——CI/无 KEY 机器不受影响。
 */
@EnabledIfEnvironmentVariable(named = "LLM_API_KEY", matches = ".+")
class OpenAiCompatClientRealTest {

    @Test
    @DisplayName("真实 KEY：发一条消息收回复，打印 token 用量")
    void real_chat_prints_reply_and_usage() {
        LlmProperties props = new LlmProperties(
                System.getenv("LLM_BASE_URL"),
                System.getenv("LLM_API_KEY"),
                System.getenv("LLM_MODEL"));
        LlmClient client = new OpenAiCompatClient(WebClient.builder().build(), props);

        ChatResponse resp = client.chat(List.of(
                Message.system("你是一个简洁的助手"),
                Message.user("用一句话介绍你自己")));

        System.out.println("[模型] " + props.model());
        System.out.println("[回复] " + resp.firstMessage().content());
        System.out.println("[结束原因] " + resp.finishReason());
        System.out.println("[token 用量] prompt=" + resp.usageOrZero().promptTokens()
                + " completion=" + resp.usageOrZero().completionTokens()
                + " total=" + resp.usageOrZero().totalTokens());

        assertThat(resp.firstMessage().content()).isNotBlank();
        assertThat(resp.finishReason()).isEqualTo("stop");
        assertThat(resp.usageOrZero().totalTokens()).isPositive();
    }
}
