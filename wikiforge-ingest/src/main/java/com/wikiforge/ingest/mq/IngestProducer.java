package com.wikiforge.ingest.mq;

import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** MQ 生产者：编译任务 / 死信 / 发布事件，三个出口收一处 */
@Component
public class IngestProducer {

    private static final Logger log = LoggerFactory.getLogger(IngestProducer.class);

    private final RocketMQTemplate template;

    public IngestProducer(RocketMQTemplate template) {
        this.template = template;
    }

    /** 投递编译任务（上传接口秒回的关键：重活交给 worker） */
    public void sendCompileTask(IngestMessage message) {
        template.syncSend(TopicNames.INGEST_TASK, message);
        log.info("编译任务已入队: taskId={}", message.taskId());
    }

    /** 死信：重试到顶的任务，人工处置入口 */
    public void sendDlq(IngestMessage message, String error) {
        template.syncSend(TopicNames.INGEST_DLQ, message);
        log.warn("任务进死信: taskId={} error={}", message.taskId(), error);
    }

    /** 广播页面发布事件（确认发布成功后调用） */
    public void publishPagePublished(PagePublishedEvent event) {
        template.syncSend(TopicNames.PAGE_PUBLISHED, event);
        log.info("事件已发布: page.published taskId={} pages={}", event.taskId(), event.pageCount());
    }
}
