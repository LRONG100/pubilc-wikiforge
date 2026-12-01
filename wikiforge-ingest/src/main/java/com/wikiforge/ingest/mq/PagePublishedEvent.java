package com.wikiforge.ingest.mq;

import java.util.List;

/** 页面发布事件：confirm 成功后广播（事件驱动解耦的起点） */
public record PagePublishedEvent(Long taskId, String sourceName, List<String> pageTitles, long pageCount) {
}
