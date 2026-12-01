package com.wikiforge.engine.llm;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 引擎的装配入口：admin 启动类扫到 com.wikiforge 后，这里自动生效。
 * 引擎模块只"提供" Bean 定义，不感知谁在用它——为 stage-8 的 MCP/多运行时留路。
 */
@Configuration
@EnableConfigurationProperties(LlmProperties.class)
public class LlmClientConfig {

    @Bean
    public LlmClient llmClient(LlmProperties properties) {
        return new OpenAiCompatClient(WebClient.builder().build(), properties);
    }

    @Bean
    public VisionClient visionClient(LlmProperties properties) {
        return new OpenAiCompatVisionClient(WebClient.builder().build(), properties);
    }
}
