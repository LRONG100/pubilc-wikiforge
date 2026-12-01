package com.wikiforge.admin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * WikiForge 统一入口（一期单体：admin 聚合所有业务模块）。
 *
 * scanBasePackages = "com.wikiforge" 是关键：
 * 各模块的 Bean（含 common 的 GlobalExceptionHandler）都挂在 com.wikiforge.* 包下，
 * 扫描根包放到 com.wikiforge 才能全部收进来；只扫 com.wikiforge.admin 会漏掉别的模块。
 */
@SpringBootApplication(scanBasePackages = "com.wikiforge")
public class WikiForgeAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(WikiForgeAdminApplication.class, args);
    }
}
