package com.wikiforge.admin.demo;

import com.wikiforge.ingest.IngestPlan;
import com.wikiforge.ingest.IngestService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * CLI 触发口：java -jar app.jar --ingest.file=xxx.md [--ingest.confirm]
 * 不带参数时什么都不做（Web 服务照常启动）。
 */
@Component
public class IngestCliRunner implements ApplicationRunner {

    private final IngestService ingestService;

    public IngestCliRunner(IngestService ingestService) {
        this.ingestService = ingestService;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        String file = firstOption(args, "ingest.file");
        if (file == null) {
            return;
        }
        byte[] content = Files.readAllBytes(Path.of(file));
        String name = Path.of(file).getFileName().toString();
        System.out.println("[ingest] 归一化 + 编译（同步模式）: " + name);
        IngestPlan plan = ingestService.planSyncBytes(name, content);
        System.out.println("[ingest] 任务 " + plan.taskId() + " 状态=" + plan.status()
                + " 页面=" + plan.pages().size() + " token=" + plan.totalTokens());
        for (IngestPlan.PlannedPage p : plan.pages()) {
            System.out.println("  - " + p.action() + " " + p.type() + " 「" + p.title() + "」");
        }
        if (args.containsOption("ingest.confirm")) {
            ingestService.confirm(plan.taskId());
            System.out.println("[ingest] 已确认发布，index/log 已更新");
        } else {
            System.out.println("[ingest] 计划已暂存（未动 wiki）。加 --ingest.confirm 确认发布，或调用 POST /api/ingest/"
                    + plan.taskId() + "/confirm");
        }
    }

    private static String firstOption(ApplicationArguments args, String key) {
        java.util.List<String> values = args.getOptionValues(key);
        return (values == null || values.isEmpty()) ? null : values.get(0);
    }
}
