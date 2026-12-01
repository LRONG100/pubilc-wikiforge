package com.wikiforge.query;

import com.wikiforge.common.api.Result;
import com.wikiforge.query.search.SearchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 问答入口：提问 → 引用式回答；有价值的答案沉淀回写。
 */
@RestController
@RequestMapping("/api/query")
public class QueryController {

    private final QueryService queryService;
    private final SearchService searchService;

    public QueryController(QueryService queryService, SearchService searchService) {
        this.queryService = queryService;
        this.searchService = searchService;
    }

    public record AskRequest(String question) {
    }

    public record FilebackRequest(String question, String answer, String title) {
    }

    @PostMapping
    public Result<QueryService.QueryResponse> ask(@RequestBody AskRequest req) {
        return Result.ok(queryService.ask(req.question()));
    }

    /** 答案沉淀为 SYNTHESIS 页（知识复利闭环） */
    @PostMapping("/fileback")
    public Result<Long> fileback(@RequestBody FilebackRequest req) {
        return Result.ok(queryService.fileback(req.question(), req.answer(), req.title()));
    }

    /** 全量重建检索索引（修复/初始化用） */
    @PostMapping("/reindex")
    public Result<Integer> reindex() {
        return Result.ok(searchService.reindexAll());
    }

    /** 最近的提问历史（问答框的快捷入口） */
    @GetMapping("/history")
    public Result<java.util.List<com.wikiforge.query.store.QueryLogDO>> history() {
        return Result.ok(queryService.recentQuestions());
    }
}
