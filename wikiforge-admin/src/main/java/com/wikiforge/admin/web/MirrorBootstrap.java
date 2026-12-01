package com.wikiforge.admin.web;

import com.wikiforge.kernel.service.PageService;
import com.wikiforge.ingest.WikiIndexService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 镜像自举：启动时如果 DB 是空的但文件真相源里有知识（新库/换机/容器重建），
 * 自动从文件重建镜像——"文件是真相，DB 是镜像"的兑现。
 * 没有它，docker compose up 的全新 MySQL 会让知识库看起来"空了"。
 */
@Component
public class MirrorBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MirrorBootstrap.class);

    private final PageService pageService;
    private final WikiIndexService indexService;

    public MirrorBootstrap(PageService pageService, WikiIndexService indexService) {
        this.pageService = pageService;
        this.indexService = indexService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!pageService.list(null).isEmpty()) {
            return; // 镜像健康，无需自举
        }
        int n = pageService.rebuildFromFiles();
        if (n > 0) {
            indexService.rebuildIndex();
            log.info("【镜像自举】DB 为空，从文件真相源重建 {} 个页面（知识库已恢复）", n);
        }
    }
}
