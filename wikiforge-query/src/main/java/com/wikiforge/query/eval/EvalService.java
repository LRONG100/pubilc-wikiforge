package com.wikiforge.query.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.query.QueryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * golden-set 评测 ★——"把效果变成可讲的数字"。
 *
 * 设计原则（评测怎么不自欺）：
 * - 问题来自**真实追问**（这 20 问全是本项目开发中真的问过的问题）；
 * - 打分靠**可验证的机械标准**（关键词覆盖 + 引用有效 + 状态），不请"感觉评委"；
 * - 报告落盘可复查，数字没跑出来之前绝不对外公布。
 */
@Service
public class EvalService {

    private static final Logger log = LoggerFactory.getLogger(EvalService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final QueryService queryService;
    private final PageService pageService;

    public EvalService(QueryService queryService, PageService pageService) {
        this.queryService = queryService;
        this.pageService = pageService;
    }

    /** 单题打分结果 */
    public record EvalItem(int id, String question, boolean completed, double coverage,
                           int citations, int invalidCitations, long tokens, String note) {
    }

    /** 评测报告 */
    public record EvalReport(int total, double avgCoverage, double citationValidRate,
                             long totalTokens, List<EvalItem> items, String markdownPath) {
    }

    /** 跑评测（limit>0 只跑前 N 题——冒烟用） */
    @SuppressWarnings("unchecked")
    public EvalReport run(int limit) {
        List<Map<String, Object>> golden = loadGoldenSet();
        if (limit > 0 && limit < golden.size()) {
            golden = golden.subList(0, limit);
        }
        List<EvalItem> items = new ArrayList<>();
        int coverageHits = 0;
        int citations = 0;
        int invalidCitations = 0;
        long tokens = 0;

        var pageTitles = pageService.list(null).stream()
                .map(p -> p.getTitle()).collect(java.util.stream.Collectors.toSet());

        for (Map<String, Object> g : golden) {
            int id = (int) g.get("id");
            String question = (String) g.get("question");
            List<String> mustInclude = (List<String>) g.getOrDefault("must_include", List.of());
            String note = (String) g.getOrDefault("note", "");
            log.info("评测 [{}/{}]: {}", items.size() + 1, golden.size(), question);
            QueryService.QueryResponse resp = queryService.ask(question);
            String answer = resp.answer() == null ? "" : resp.answer().toLowerCase(Locale.ROOT);

            int hits = 0;
            for (String kw : mustInclude) {
                if (answer.contains(kw.toLowerCase(Locale.ROOT))) {
                    hits++;
                }
            }
            double coverage = mustInclude.isEmpty() ? 1.0 : (double) hits / mustInclude.size();
            if (coverage >= 0.5) {
                coverageHits++;
            }
            int validCites = 0;
            for (String c : resp.citedPages()) {
                citations++;
                if (pageTitles.contains(c)) {
                    validCites++;
                } else {
                    invalidCitations++;
                }
            }
            tokens += resp.totalTokens();
            items.add(new EvalItem(id, question, "COMPLETED".equals(resp.status()),
                    coverage, validCites, invalidCitations, resp.totalTokens(), note));
        }

        double avgCoverage = items.stream().mapToDouble(EvalItem::coverage).average().orElse(0);
        double citationValidRate = citations == 0 ? 1.0 : (double) (citations - invalidCitations) / citations;
        EvalReport report = new EvalReport(items.size(), avgCoverage, citationValidRate, tokens, items, null);
        String path = writeMarkdown(report);
        EvalReport finalReport = new EvalReport(report.total(), report.avgCoverage(),
                report.citationValidRate(), report.totalTokens(), report.items(), path);
        log.info("评测完成: 总题数={} 平均覆盖率={} 引用有效率={} 总tokens={}",
                finalReport.total(), String.format("%.1f%%", finalReport.avgCoverage() * 100),
                String.format("%.1f%%", finalReport.citationValidRate() * 100), finalReport.totalTokens());
        return finalReport;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> loadGoldenSet() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("eval/golden-set.json")) {
            return MAPPER.readValue(in, List.class);
        } catch (Exception e) {
            throw new IllegalStateException("golden-set 加载失败", e);
        }
    }

    private String writeMarkdown(EvalReport report) {
        try {
            Path dir = Path.of("data", "eval");
            Files.createDirectories(dir);
            Path file = dir.resolve("report-" + LocalDate.now() + ".md");
            StringBuilder sb = new StringBuilder("# WikiForge 评测报告（" + LocalDate.now() + "）\n\n");
            sb.append("| 指标 | 数值 |\n|---|---|\n");
            sb.append("| 题目数 | ").append(report.total()).append(" |\n");
            sb.append("| 平均关键词覆盖率 | ").append(String.format("%.1f%%", report.avgCoverage() * 100)).append(" |\n");
            sb.append("| 引用有效率 | ").append(String.format("%.1f%%", report.citationValidRate() * 100)).append(" |\n");
            sb.append("| 总 token | ").append(report.totalTokens()).append(" |\n\n");
            sb.append("| # | 问题 | 完成 | 覆盖率 | 引用 | tokens |\n|---|---|---|---|---|---|\n");
            for (EvalItem i : report.items()) {
                sb.append("| ").append(i.id()).append(" | ").append(i.question())
                        .append(" | ").append(i.completed() ? "✅" : "❌")
                        .append(" | ").append(String.format("%.0f%%", i.coverage() * 100))
                        .append(" | ").append(i.citations())
                        .append(" | ").append(i.tokens()).append(" |\n");
            }
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
            return file.toAbsolutePath().toString();
        } catch (Exception e) {
            log.warn("报告写盘失败: {}", e.getMessage());
            return null;
        }
    }
}
