package com.wikiforge.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.kernel.model.PageDO;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.kernel.store.PageFileStore;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Map;

/**
 * index.md（内容目录）与 log.md（时间线）的维护——**机械更新，不劳烦 LLM**。
 * 可确定的工作程序做，LLM 只做需要理解的工作：这是成本与可靠性的双重优化。
 */
@Service
public class WikiIndexService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final PageService pageService;
    private final PageFileStore fileStore;

    public WikiIndexService(PageService pageService, PageFileStore fileStore) {
        this.pageService = pageService;
        this.fileStore = fileStore;
    }

    /** 按当前页表全量重建 index.md */
    public void rebuildIndex() {
        StringBuilder sb = new StringBuilder("# index — WikiForge 知识库目录\n\n> 本文件由系统在每次 ingest 后重建。\n");
        for (PageType type : PageType.values()) {
            sb.append("\n## ").append(type.dir()).append("\n\n");
            for (PageDO page : pageService.list(type)) {
                sb.append("- [[").append(page.getTitle()).append("]]：").append(summaryOf(page)).append('\n');
            }
        }
        fileStore.writeRoot("index.md", sb.toString());
    }

    /** 追加一条日志（append-only） */
    public void appendLog(String entry) {
        String header = "# log — 操作时间线（append-only）\n";
        String existing = fileStore.readRootIfExists("log.md");
        if (existing == null || existing.isBlank()) {
            existing = header;
        }
        fileStore.writeRoot("log.md", existing + "\n## [" + LocalDate.now() + "] " + entry + "\n");
    }

    private static String summaryOf(PageDO page) {
        try {
            Map<String, Object> extras = MAPPER.readValue(
                    page.getFrontmatterJson() == null ? "{}" : page.getFrontmatterJson(), Map.class);
            Object s = extras.get("summary");
            return s == null ? "" : String.valueOf(s);
        } catch (Exception e) {
            return "";
        }
    }
}
