package com.wikiforge.lint;

import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.lint.store.LintIssueDO;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 体检集成测试：埋三类缺陷 → 机械校验全抓出 → issue 闭环。
 * 零 LLM（LLM 校验另有路径）——确定性问题用确定性方法。
 */
@SpringBootTest(classes = LintServiceIT.LintTestApp.class, properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/schema-kernel.sql,classpath:sql/schema-lint.sql",
        "wiki.root=target/it-wiki-lint"
})
@Testcontainers(disabledWithoutDocker = true)
@Import(LintServiceIT.FakeConfig.class)
class LintServiceIT {

    @Container
    @ServiceConnection
    static MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @ComponentScan(basePackages = {"com.wikiforge.kernel", "com.wikiforge.engine", "com.wikiforge.lint"},
            excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                    pattern = "com\\.wikiforge\\.lint\\.mq\\..*"))
    public static class LintTestApp {
    }

    @Configuration
    static class FakeConfig {
        @Bean
        @Primary
        LlmClient fakeLlm() {
            return new LlmClient() {
                @Override
                public ChatResponse chat(List<com.wikiforge.engine.llm.Message> messages,
                                         List<com.wikiforge.engine.llm.ToolSpec> tools) {
                    throw new IllegalStateException("机械校验不应调用 LLM");
                }

                @Override
                public String model() {
                    return "fake";
                }
            };
        }
    }

    @Autowired
    LintService lintService;

    @Autowired
    PageService pageService;

    @Test
    @DisplayName("埋缺陷：死链/孤儿/index 遗漏全抓出；重复体检不重复记；issue 可关闭")
    void mechanical_check_catches_all() {
        // 埋缺陷：A 引用不存在的页（死链）；A、B 都没人引用（孤儿）；都不在 index（遗漏）
        pageService.create("lint页A", PageType.ENTITY, "关联 [[不存在的页]]。", Map.of("summary", "A"));
        pageService.create("lint页B", PageType.CONCEPT, "孤立内容。", Map.of("summary", "B"));

        LintService.LintReport report = lintService.run(false);
        assertThat(report.deadLinks()).isGreaterThanOrEqualTo(1);
        assertThat(report.orphans()).isGreaterThanOrEqualTo(2);
        assertThat(report.indexMissing()).isGreaterThanOrEqualTo(2);
        assertThat(report.newIssues()).isNotEmpty();

        // 重复体检：同一批 OPEN issue 不重复记
        LintService.LintReport again = lintService.run(false);
        assertThat(again.newIssues()).isEmpty();

        // issue 闭环：关闭后状态变 FIXED
        LintIssueDO first = report.newIssues().get(0);
        lintService.close(first.getId(), "FIXED");
        assertThat(lintService.list("FIXED")).extracting("id").contains(first.getId());
    }
}
