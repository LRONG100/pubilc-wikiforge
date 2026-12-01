package com.wikiforge.query.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.wikiforge.kernel.model.PageDO;
import com.wikiforge.kernel.service.PageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 页面检索（"定位层"）：ES 全文检索为主，ES 不可用时降级 MySQL LIKE。
 * 降级是认真的：知识库的"定位"不能因为检索集群抖动就停摆——
 * 回答质量可能下降（LIKE 很糙），但问答不中断。
 */
@Service
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);
    private static final String INDEX = "wikiforge-pages";

    private final ElasticsearchClient esClient;
    private final PageService pageService;

    public SearchService(ElasticsearchClient esClient, PageService pageService) {
        this.esClient = esClient;
        this.pageService = pageService;
    }

    /** 页面发布/更新后刷索引（page.published 事件驱动） */
    public void index(PageDO page) {
        try {
            esClient.index(i -> i.index(INDEX)
                    .id(String.valueOf(page.getId()))
                    .document(toDoc(page)));
        } catch (Exception e) {
            log.warn("ES 索引失败（不影响主链路）: {}", e.getMessage());
        }
    }

    /** 启动/修复用：全量重建索引 */
    public int reindexAll() {
        int n = 0;
        for (PageDO page : pageService.list(null)) {
            index(page);
            n++;
        }
        return n;
    }

    /** 关键词检索：返回候选页面（标题/摘要/正文命中） */
    public List<SearchDoc> search(String query, int limit) {
        try {
            SearchResponse<SearchDoc> resp = esClient.search(s -> s
                            .index(INDEX)
                            .query(q -> q.multiMatch(m -> m
                                    .query(query)
                                    .fields("title^3", "summary^2", "content")))
                            .size(limit),
                    SearchDoc.class);
            List<SearchDoc> docs = new ArrayList<>();
            for (Hit<SearchDoc> hit : resp.hits().hits()) {
                docs.add(hit.source());
            }
            return docs;
        } catch (Exception e) {
            log.warn("ES 检索失败，降级 MySQL LIKE: {}", e.getMessage());
            return fallbackSearch(query, limit);
        }
    }

    /** 降级路径：粗暴但可靠 */
    private List<SearchDoc> fallbackSearch(String query, int limit) {
        String q = query.toLowerCase();
        List<SearchDoc> docs = new ArrayList<>();
        for (PageDO page : pageService.list(null)) {
            String hay = (page.getTitle() + " " + page.getContent()).toLowerCase();
            if (hay.contains(q)) {
                docs.add(toDoc(page));
                if (docs.size() >= limit) {
                    break;
                }
            }
        }
        return docs;
    }

    private static SearchDoc toDoc(PageDO page) {
        return new SearchDoc(page.getId(), page.getTitle(), page.getType(),
                extractSummary(page), page.getContent());
    }

    private static String extractSummary(PageDO page) {
        try {
            if (page.getFrontmatterJson() == null) {
                return "";
            }
            Map<?, ?> extras = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(page.getFrontmatterJson(), Map.class);
            Object s = extras.get("summary");
            return s == null ? "" : String.valueOf(s);
        } catch (Exception e) {
            return "";
        }
    }
}
