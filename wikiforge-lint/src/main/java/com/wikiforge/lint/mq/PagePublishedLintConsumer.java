package com.wikiforge.lint.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.lint.LintService;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * page.published 订阅者：每次发布自动跑一次机械体检（零 LLM、毫秒级）。
 * 事件驱动的第二个回报——发布链路依然不认识本消费者。
 */
@Component
@RocketMQMessageListener(topic = "wikiforge-page-published", consumerGroup = "wikiforge-lint-cg")
public class PagePublishedLintConsumer implements RocketMQListener<MessageExt> {

    private static final Logger log = LoggerFactory.getLogger(PagePublishedLintConsumer.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final LintService lintService;

    public PagePublishedLintConsumer(LintService lintService) {
        this.lintService = lintService;
    }

    record PublishedEvent(Long taskId, String sourceName, java.util.List<String> pageTitles, long pageCount) {
    }

    @Override
    public void onMessage(MessageExt message) {
        try {
            PublishedEvent event = MAPPER.readValue(message.getBody(), PublishedEvent.class);
            LintService.LintReport report = lintService.run(false);
            log.info("【事件】page.published → 自动体检: task={} 新发现 issue={}（死链{} 孤儿{} index遗漏{}）",
                    event.taskId(), report.newIssues().size(),
                    report.deadLinks(), report.orphans(), report.indexMissing());
        } catch (Exception e) {
            log.warn("自动体检失败（不影响主链路）: {}", e.getMessage());
        }
    }
}
