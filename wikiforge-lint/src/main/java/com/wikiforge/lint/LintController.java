package com.wikiforge.lint;

import com.wikiforge.common.api.Result;
import com.wikiforge.lint.store.LintIssueDO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 体检入口：跑体检 → 看 issue → 人拍板关闭。
 */
@RestController
@RequestMapping("/api/lint")
public class LintController {

    private final LintService lintService;

    public LintController(LintService lintService) {
        this.lintService = lintService;
    }

    /** 跑体检（withLlm=true 附带矛盾审校，慢且花 token） */
    @PostMapping("/run")
    public Result<LintService.LintReport> run(@RequestParam(defaultValue = "false") boolean withLlm) {
        return Result.ok(lintService.run(withLlm));
    }

    @GetMapping("/issues")
    public Result<List<LintIssueDO>> issues(@RequestParam(required = false) String status) {
        return Result.ok(lintService.list(status));
    }

    /** 人拍板：close?resolution=FIXED|IGNORED */
    @PostMapping("/issues/{id}/close")
    public Result<Void> close(@PathVariable Long id,
                              @RequestParam(defaultValue = "FIXED") String resolution) {
        lintService.close(id, resolution);
        return Result.ok();
    }
}
