package com.wikiforge.ingest.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.ingest.IngestService;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 编译任务消费者 ★——at-least-once + 消费幂等 + 退避重试 + 死信 的落点。
 *
 * MQ 语义（设计解说）：
 * - RocketMQ 投递语义是 at-least-once：消息**可能重复、绝不会丢**；
 * - 所以消费端必须幂等：compileTask 里的状态门保证重复投递零副作用；
 * - 失败处理：抛异常 = 交回 broker，按延迟级别**退避重试**；
 * - 重试到顶（第 3 次仍失败）→ 自己发进死信 topic + 任务标 DLQ，等人工处置。
 */
@Component
@RocketMQMessageListener(topic = TopicNames.INGEST_TASK, consumerGroup = "wikiforge-ingest-compile-cg")
public class IngestCompileConsumer implements RocketMQListener<MessageExt> {

    private static final Logger log = LoggerFactory.getLogger(IngestCompileConsumer.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 重试到顶阈值：msg.getReconsumeTimes() >= 该值 → 死信（共尝试 3 次） */
    static final int MAX_RECONSUMES = 2;

    private final IngestService ingestService;
    private final IngestProducer producer;

    public IngestCompileConsumer(IngestService ingestService, IngestProducer producer) {
        this.ingestService = ingestService;
        this.producer = producer;
    }

    /** 纯函数：第 N 次重投时该不该进死信（单测友好） */
    static boolean shouldDeadLetter(int reconsumeTimes) {
        return reconsumeTimes >= MAX_RECONSUMES;
    }

    @Override
    public void onMessage(MessageExt message) {
        IngestMessage payload;
        try {
            payload = parse(message);
        } catch (Exception e) {
            // 毒消息（解析不了）：直接死信，绝不无限重试
            log.error("消息体无法解析，直接死信: {}", e.getMessage());
            producer.sendDlq(new IngestMessage(null, "unparseable:" + message.getMsgId()), e.getMessage());
            return;
        }
        int reconsumeTimes = message.getReconsumeTimes();
        log.info("收到编译消息: taskId={} 第 {} 次投递", payload.taskId(), reconsumeTimes + 1);
        try {
            ingestService.compileTask(payload.taskId());
        } catch (Exception e) {
            boolean dead;
            try {
                dead = ingestService.recordFailure(payload.taskId(), e.getMessage(), shouldDeadLetter(reconsumeTimes));
            } catch (Exception bookkeepingError) {
                // 记账都失败（如任务不存在=毒消息）：直接死信，防止无限重投
                log.warn("失败记账异常，按毒消息直接死信: {}", bookkeepingError.getMessage());
                dead = true;
            }
            if (dead) {
                // 发进死信后 return（正常消费）——不再触发重投
                producer.sendDlq(payload, e.getMessage());
                return;
            }
            // 抛出 = 交回 broker，按延迟级别退避重试
            throw new IllegalStateException("编译失败待重试: taskId=" + payload.taskId(), e);
        }
    }

    private static IngestMessage parse(MessageExt message) {
        try {
            return MAPPER.readValue(message.getBody(), IngestMessage.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("消息体解析失败: " + new String(message.getBody()), e);
        }
    }
}
