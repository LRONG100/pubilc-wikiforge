package com.wikiforge.admin.web;

import com.wikiforge.common.api.Result;
import com.wikiforge.ingest.mq.IngestMessage;
import com.wikiforge.ingest.mq.IngestProducer;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MQ 混沌演练入口（运维演练功能）：故意投毒消息，验证"失败→重试→死信"链路。
 * 正常业务永远不会调它——但生产系统就该有这种"消防演习"按钮。
 */
@RestController
@RequestMapping("/api/ingest/drill")
public class IngestDrillController {

    private final IngestProducer producer;

    public IngestDrillController(IngestProducer producer) {
        this.producer = producer;
    }

    /** 投递一条指向不存在任务的消息 → 预期：消费者重试 2 次后进死信 topic */
    @PostMapping("/poison")
    public Result<String> poison(@RequestParam(defaultValue = "999999") Long taskId) {
        producer.sendCompileTask(new IngestMessage(taskId, "drill-poison"));
        return Result.ok("毒消息已投递 taskId=" + taskId + "——观察日志出现「任务进死信」即演练通过");
    }
}
