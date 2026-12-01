package com.wikiforge.ingest.mq;

/** Topic 命名（一处常量，全项目引用） */
public final class TopicNames {

    /** 编译任务队列：上传 → 入队 → worker 消费编译（RocketMQ topic 只允许字母数字-_%，不能有点号） */
    public static final String INGEST_TASK = "wikiforge-ingest-task";

    /** 死信队列：重试到顶仍失败的任务，人工处置 */
    public static final String INGEST_DLQ = "wikiforge-ingest-dlq";

    /** 事件总线：页面发布事件（lint 增量体检/索引刷新/通知都订阅它） */
    public static final String PAGE_PUBLISHED = "wikiforge-page-published";

    private TopicNames() {
    }
}
