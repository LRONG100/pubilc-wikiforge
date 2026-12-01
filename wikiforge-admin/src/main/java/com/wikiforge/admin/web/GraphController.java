package com.wikiforge.admin.web;

import com.wikiforge.common.api.Result;
import com.wikiforge.kernel.service.PageGraph;
import com.wikiforge.kernel.service.PageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 知识图谱数据（前端 EGraph 可视化用） */
@RestController
@RequestMapping("/api/graph")
public class GraphController {

    private final PageService pageService;

    public GraphController(PageService pageService) {
        this.pageService = pageService;
    }

    @GetMapping
    public Result<PageGraph> graph() {
        return Result.ok(pageService.graph());
    }
}
