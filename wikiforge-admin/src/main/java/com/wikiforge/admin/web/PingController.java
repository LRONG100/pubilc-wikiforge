package com.wikiforge.admin.web;

import com.wikiforge.common.api.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 存活探针：阶段 0 用来验证"骨架能跑通"。
 * 顺带示范了本项目的接口规范：返回统一 Result，不裸返回字符串。
 */
@RestController
@RequestMapping("/api")
public class PingController {

    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.ok("pong");
    }
}
