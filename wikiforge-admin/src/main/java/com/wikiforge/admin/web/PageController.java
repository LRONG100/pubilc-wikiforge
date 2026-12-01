package com.wikiforge.admin.web;

import com.wikiforge.common.api.BizException;
import com.wikiforge.common.api.Result;
import com.wikiforge.kernel.model.PageDO;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageDetail;
import com.wikiforge.kernel.service.PageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 知识页 REST：建页 / 改页 / diff / 回滚 四连（stage-3 验收动线）。
 * 全部薄封装——业务规则一根线收敛在 PageService。
 */
@RestController
@RequestMapping("/api/pages")
public class PageController {

    private final PageService pageService;
    private final com.wikiforge.ingest.WikiIndexService indexService;

    public PageController(PageService pageService, com.wikiforge.ingest.WikiIndexService indexService) {
        this.pageService = pageService;
        this.indexService = indexService;
    }

    public record CreatePageRequest(String title, String type, String content,
                                    Map<String, Object> frontmatter) {
    }

    public record UpdatePageRequest(String content, Integer expectedVersion, String opBy,
                                    Map<String, Object> frontmatter) {
    }

    public record RollbackRequest(Integer toVersion) {
    }

    @PostMapping
    public Result<PageDetail> create(@RequestBody CreatePageRequest req) {
        return Result.ok(pageService.create(req.title(), parseType(req.type()), req.content(), req.frontmatter()));
    }

    @GetMapping("/{id}")
    public Result<PageDetail> detail(@PathVariable Long id) {
        return Result.ok(pageService.detail(id));
    }

    @PutMapping("/{id}")
    public Result<PageDetail> update(@PathVariable Long id, @RequestBody UpdatePageRequest req) {
        return Result.ok(pageService.update(id, req.content(), req.frontmatter(),
                req.expectedVersion(), req.opBy()));
    }

    @GetMapping("/{id}/diff")
    public Result<String> diff(@PathVariable Long id,
                               @RequestParam Integer from,
                               @RequestParam Integer to) {
        return Result.ok(pageService.diff(id, from, to));
    }

    @PostMapping("/{id}/rollback")
    public Result<PageDetail> rollback(@PathVariable Long id, @RequestBody RollbackRequest req) {
        return Result.ok(pageService.rollback(id, req.toVersion()));
    }

    /** 删除（垃圾页/建错页）：文件进 .trash/ 回收站，可反悔 */
    @org.springframework.web.bind.annotation.DeleteMapping("/{id}")
    public Result<String> delete(@PathVariable Long id) {
        return Result.ok(pageService.delete(id));
    }

    /** 镜像重建：从文件真相源重建 DB 镜像（灾难恢复/换机迁移） */
    @PostMapping("/rebuild")
    public Result<Integer> rebuild() {
        int n = pageService.rebuildFromFiles();
        indexService.rebuildIndex();
        return Result.ok(n);
    }

    @GetMapping
    public Result<List<PageDO>> list(@RequestParam(required = false) String type) {
        return Result.ok(pageService.list(type == null || type.isBlank() ? null : parseType(type)));
    }

    private static PageType parseType(String type) {
        try {
            return PageType.fromName(type);
        } catch (IllegalArgumentException e) {
            throw new BizException(400, e.getMessage());
        }
    }
}
