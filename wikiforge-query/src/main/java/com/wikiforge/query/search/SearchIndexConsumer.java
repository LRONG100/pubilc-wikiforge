package com.wikiforge.query.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.kernel.store.PageMapper;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * page.published 事件订阅者：页面发布 → 自动刷 ES 索引。
 * 事件驱动解耦的第一个真实回报——ingest 主链路不认识本消费者。
 */
@Component
@RocketMQMessageListener(topic = "wikiforge-page-published", consumerGroup = "wikiforge-search-cg")
public class SearchIndexConsumer implements RocketMQListener<MessageExt> {

    private static final Logger log = LoggerFactory.getLogger(SearchIndexConsumer.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final SearchService searchService;
    private final PageMapper pageMapper;

    public SearchIndexConsumer(SearchService searchService, PageMapper pageMapper) {
        this.searchService = searchService;
        this.pageMapper = pageMapper;
    }

    record PublishedEvent(Long taskId, String sourceName, List<String> pageTitles, long pageCount) {
    }

    @Override
    public void onMessage(MessageExt message) {
        try {
            PublishedEvent event = MAPPER.readValue(message.getBody(), PublishedEvent.class);
            for (String title : event.pageTitles()) {
                pageMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.wikiforge.kernel.model.PageDO>()
                                .eq(com.wikiforge.kernel.model.PageDO::getTitle, title))
                        .forEach(searchService::index);
            }
            log.info("索引已刷新: task={} pages={}", event.taskId(), event.pageTitles().size());
        } catch (Exception e) {
            log.warn("索引刷新失败（下一次 lint/reindex 修复，不影响主链路）: {}", e.getMessage());
        }
    }
}
