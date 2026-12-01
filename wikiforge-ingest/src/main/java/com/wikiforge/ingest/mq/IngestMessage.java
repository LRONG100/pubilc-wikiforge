package com.wikiforge.ingest.mq;

/** 编译任务消息：只带 ID 不带正文（正文在任务表里，消息保持轻量） */
public record IngestMessage(Long taskId, String sourceName) {
}
