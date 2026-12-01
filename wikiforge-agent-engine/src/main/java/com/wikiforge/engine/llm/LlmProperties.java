package com.wikiforge.engine.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LLM 接入配置：从 application.yml 的 llm.* 读取（yml 里再从环境变量取值）。
 * record + 构造绑定：不可变、免写 setter——Spring Boot 3 原生支持。
 */
@ConfigurationProperties(prefix = "llm")
public record LlmProperties(String baseUrl, String apiKey, String model) {
}
