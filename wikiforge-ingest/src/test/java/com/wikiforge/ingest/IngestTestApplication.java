package com.wikiforge.ingest;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * 集成测试最小启动类。
 * 排除 mq 包：@RocketMQMessageListener 监听器会要求真 broker 配置——
 * 测试用假 Producer + 直接调服务方法，保持无外部依赖（真 MQ 的行为在验收阶段验证）。
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(
        basePackages = "com.wikiforge",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.REGEX,
                pattern = "com\\.wikiforge\\.ingest\\.mq\\..*"))
public class IngestTestApplication {
}
