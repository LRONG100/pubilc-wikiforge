package com.wikiforge.admin.web;

import com.wikiforge.common.api.Result;
import com.wikiforge.query.eval.EvalService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** golden-set 评测入口：跑分出报告（limit 供冒烟） */
@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final EvalService evalService;

    public EvalController(EvalService evalService) {
        this.evalService = evalService;
    }

    @PostMapping("/run")
    public Result<EvalService.EvalReport> run(@RequestParam(defaultValue = "0") int limit) {
        return Result.ok(evalService.run(limit));
    }
}
