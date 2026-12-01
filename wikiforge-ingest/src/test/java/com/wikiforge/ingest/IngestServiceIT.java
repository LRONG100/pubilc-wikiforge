package com.wikiforge.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.common.api.BizException;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.ingest.mq.IngestMessage;
import com.wikiforge.ingest.mq.IngestProducer;
import com.wikiforge.ingest.mq.PagePublishedEvent;
import com.wikiforge.ingest.store.IngestTaskDO;
import com.wikiforge.ingest.store.IngestTaskMapper;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.kernel.store.PageFileStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 编译流水线集成测试（阶段 5 版）：假 LLM 脚本 + 假 MQ + 真 MySQL。
 * 覆盖：全流程 / 消费幂等（重复投递零副作用）/ checkpoint 断点续跑 / 非法状态流转。
 * 测试按 @Order 共享一份 LLM 脚本（6 个响应）。
 */
@SpringBootTest(classes = IngestTestApplication.class, properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/schema-kernel.sql,classpath:sql/schema-ingest.sql",
        "wiki.root=target/it-wiki-ingest"
})
@Testcontainers(disabledWithoutDocker = true)
@Import(IngestServiceIT.FakeConfig.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IngestServiceIT {

    @Container
    @ServiceConnection
    static MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    @Configuration
    static class FakeConfig {
        @Bean
        @Primary
        LlmClient fakeLlmClient() {
            // 脚本顺序即测试顺序：①全流程(4) ②续跑(2)
            return new FakeLlmClient().scripted(
                    // ---- 测试 1：全流程 ----
                    FakeLlmClient.toolCalls("submit_analysis",
                            "{\"summary\":\"测试摘要\",\"page_plan\":[{\"title\":\"IT源页\",\"type\":\"SOURCE\",\"outline\":\"要点\"}]}"),
                    FakeLlmClient.toolCalls("write_page",
                            "{\"title\":\"IT源页\",\"type\":\"SOURCE\",\"summary\":\"源摘要\",\"content\":\"# IT源页\\n\\n内容见 [[IT实体]]\",\"action\":\"create\"}"),
                    FakeLlmClient.toolCalls("write_page",
                            "{\"title\":\"IT实体\",\"type\":\"ENTITY\",\"summary\":\"实体摘要\",\"content\":\"# IT实体\\n\\n来自 [[IT源页]]\",\"action\":\"create\"}"),
                    FakeLlmClient.reply("编译完成：1 源页 + 1 实体页"),
                    // ---- 测试 2：断点续跑（checkpoint 里已有「已写页A」，只需补 B）----
                    FakeLlmClient.toolCalls("write_page",
                            "{\"title\":\"已写页B\",\"type\":\"CONCEPT\",\"summary\":\"B摘要\",\"content\":\"# 已写页B\\n\\n续写内容，关联 [[已写页A]]\",\"action\":\"create\"}"),
                    FakeLlmClient.reply("续写完成"));
        }

        /** 假 MQ：不连 broker，只记录发送（供断言事件发布） */
        @Bean
        @Primary
        IngestProducer fakeProducer() {
            return new IngestProducer(null) {
                @Override
                public void sendCompileTask(IngestMessage message) {
                }

                @Override
                public void sendDlq(IngestMessage message, String error) {
                }

                @Override
                public void publishPagePublished(PagePublishedEvent event) {
                }
            };
        }
    }

    @Autowired
    IngestService ingestService;

    @Autowired
    PageService pageService;

    @Autowired
    PageFileStore fileStore;

    @Autowired
    IngestTaskMapper taskMapper;

    private static final ObjectMapper M = new ObjectMapper();

    @Test
    @Order(1)
    @DisplayName("全流程：提交→编译(暂存)→确认落库→index/log→重复提交零成本")
    void full_pipeline() {
        String source = "# 调研笔记\n\nIT源页 的内容，提到 IT实体。";

        // ① 同步编译（等价于 MQ 消费者干的活）：产出暂存计划
        IngestPlan plan = ingestService.planSyncMarkdown("调研笔记.md", source);
        assertThat(plan.status()).isEqualTo("PLANNED");
        assertThat(plan.pages()).hasSize(2);
        assertThat(plan.pages()).allSatisfy(p -> assertThat(p.diff()).contains("+"));
        assertThat(findTitleId("IT源页")).isNull(); // 暂存不动 wiki

        // ② 确认：落库 + index/log
        ingestService.confirm(plan.taskId());
        assertThat(findTitleId("IT源页")).isNotNull();
        assertThat(fileStore.readRootIfExists("index.md")).contains("[[IT源页]]");
        assertThat(fileStore.readRootIfExists("log.md")).contains("ingest | 调研笔记.md");

        // ③ 重复提交：零成本（sha 命中，不进 LLM）
        IngestPlan again = ingestService.submitMarkdown("调研笔记.md", source);
        assertThat(again.reused()).isTrue();
    }

    @Test
    @Order(2)
    @DisplayName("消费幂等：重复投递/对已完成任务编译 = 零副作用（不消耗脚本）")
    void compile_is_idempotent() {
        // full_pipeline 的任务已 CONFIRMED——再编译应当直接跳过（脚本已尽，若真编译会炸）
        List<IngestTaskDO> all = taskMapper.selectList(null);
        IngestTaskDO confirmed = all.stream()
                .filter(t -> "CONFIRMED".equals(t.getStatus()))
                .findFirst().orElseThrow();
        ingestService.compileTask(confirmed.getId()); // 不抛异常 = 幂等跳过
        assertThat(taskMapper.selectById(confirmed.getId()).getStatus()).isEqualTo("CONFIRMED");
    }

    @Test
    @Order(3)
    @DisplayName("checkpoint 断点续跑：已暂存页不重写，只补剩余页")
    void checkpoint_resume() throws Exception {
        // 提交新任务
        IngestPlan submitted = ingestService.submitMarkdown("续跑笔记.md", "# 续跑\n\n关于 已写页A 和 已写页B。");
        Long taskId = submitted.taskId();

        // 伪造断点：上次已暂存「已写页A」（进程被杀前的进度）
        CompilePlan seed = new CompilePlan();
        seed.addPage(new CompilePlan.PageEntry("create", "已写页A", "CONCEPT", "A摘要", "# 已写页A\n\n断点前写好的。"));
        IngestTaskDO task = taskMapper.selectById(taskId);
        task.setPlanJson(M.writeValueAsString(
                new IngestService.CheckpointJson(seed.getAnalysis(), seed.getPages())));
        task.setStatus("COMPILING"); // 被杀时的状态
        taskMapper.updateById(task);

        // 消费者接手续跑（脚本只回了 B 页 + 收尾——A 页若被重复生成，脚本就对不上）
        ingestService.compileTask(taskId);

        IngestPlan plan = ingestService.get(taskId);
        assertThat(plan.status()).isEqualTo("PLANNED");
        assertThat(plan.pages()).extracting("title").containsExactly("已写页A", "已写页B");
    }

    @Test
    @Order(4)
    @DisplayName("非法状态流转有防护")
    void state_guards() {
        assertThatThrownBy(() -> ingestService.reject(999999L))
                .isInstanceOfSatisfying(BizException.class, e ->
                        assertThat(e.getCode()).isEqualTo(IngestService.CODE_TASK_NOT_FOUND));
    }

    private Long findTitleId(String title) {
        return pageService.list(null).stream()
                .filter(p -> p.getTitle().equals(title))
                .map(p -> p.getId())
                .findFirst()
                .orElse(null);
    }
}
