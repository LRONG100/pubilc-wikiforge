package com.wikiforge.lint;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.common.api.BizException;
import com.wikiforge.engine.llm.ChatResponse;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.llm.Message;
import com.wikiforge.kernel.model.PageDO;
import com.wikiforge.kernel.model.PageLinkDO;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.kernel.store.PageLinkMapper;
import com.wikiforge.kernel.store.PageFileStore;
import com.wikiforge.lint.store.LintIssueDO;
import com.wikiforge.lint.store.LintIssueMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识库体检 ★——"编译产物可机械校验"的实现。
 *
 * 两层：
 * - 机械校验（零 LLM、毫秒级、可进 CI）：死链 / 孤儿页 / index 遗漏——确定性问题用确定性方法；
 * - LLM 校验（低频）：矛盾 / 过期结论——语义问题才用语义方法。
 *
 * 默认只报告不自动改（铁律）：发现问题记 issue，人拍板处理。
 */
@Service
public class LintService {

    private static final Logger log = LoggerFactory.getLogger(LintService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static final int CODE_ISSUE_NOT_FOUND = 10300;

    private final PageService pageService;
    private final PageLinkMapper linkMapper;
    private final PageFileStore fileStore;
    private final LintIssueMapper issueMapper;
    private final LlmClient llm;

    public LintService(PageService pageService, PageLinkMapper linkMapper, PageFileStore fileStore,
                       LintIssueMapper issueMapper, LlmClient llm) {
        this.pageService = pageService;
        this.linkMapper = linkMapper;
        this.fileStore = fileStore;
        this.issueMapper = issueMapper;
        this.llm = llm;
    }

    /** 体检报告 */
    public record LintReport(int deadLinks, int orphans, int indexMissing, int contradictions,
                             List<LintIssueDO> newIssues) {
    }

    /** 体检入口：withLlm=true 时附带 LLM 矛盾审校（慢、花 token，低频跑） */
    public LintReport run(boolean withLlm) {
        List<PageDO> pages = pageService.list(null);
        Set<String> titles = pages.stream().map(PageDO::getTitle).collect(Collectors.toSet());
        List<LintIssueDO> created = new ArrayList<>();

        // ① 死链：page_link 指向不存在的页
        Map<String, PageDO> byTitle = pages.stream()
                .collect(Collectors.toMap(PageDO::getTitle, p -> p, (a, b) -> a));
        int deadLinks = 0;
        for (PageLinkDO link : linkMapper.selectList(null)) {
            if (!byTitle.containsKey(link.getToTitle())) {
                String from = titleOf(link.getFromId(), byTitle);
                if (addIssue(created, "DEAD_LINK", "「" + from + "」→「" + link.getToTitle() + "」是死链（目标页不存在）",
                        List.of(from, link.getToTitle()))) {
                    deadLinks++;
                }
            }
        }

        // ② 孤儿页：非 SOURCE 且零入链
        Map<String, Long> inbound = new HashMap<>();
        for (PageLinkDO link : linkMapper.selectList(null)) {
            inbound.merge(link.getToTitle(), 1L, Long::sum);
        }
        int orphans = 0;
        for (PageDO page : pages) {
            boolean isSource = "SOURCE".equals(page.getType());
            if (!isSource && inbound.getOrDefault(page.getTitle(), 0L) == 0) {
                if (addIssue(created, "ORPHAN", "「" + page.getTitle() + "」是孤儿页（没有任何页面引用它）",
                        List.of(page.getTitle()))) {
                    orphans++;
                }
            }
        }

        // ③ index 遗漏：页面没进目录
        String index = fileStore.readRootIfExists("index.md");
        int indexMissing = 0;
        for (PageDO page : pages) {
            if (index == null || !index.contains("[[" + page.getTitle() + "]]")) {
                if (addIssue(created, "INDEX_MISSING", "「" + page.getTitle() + "」未收录进 index.md",
                        List.of(page.getTitle()))) {
                    indexMissing++;
                }
            }
        }

        // ④ LLM 矛盾审校（可选，低频）
        int contradictions = 0;
        if (withLlm) {
            contradictions = llmContradictionCheck(pages, created);
        }

        log.info("lint 体检完成: 死链={} 孤儿={} index遗漏={} 矛盾={}", deadLinks, orphans, indexMissing, contradictions);
        return new LintReport(deadLinks, orphans, indexMissing, contradictions, created);
    }

    public List<LintIssueDO> list(String status) {
        LambdaQueryWrapper<LintIssueDO> q = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            q.eq(LintIssueDO::getStatus, status);
        }
        return issueMapper.selectList(q.orderByDesc(LintIssueDO::getCreatedAt));
    }

    /** 人拍板：关闭 issue（FIXED/IGNORED 都是"人处理过了"） */
    public void close(Long issueId, String resolution) {
        LintIssueDO issue = issueMapper.selectById(issueId);
        if (issue == null) {
            throw new BizException(CODE_ISSUE_NOT_FOUND, "issue 不存在: " + issueId);
        }
        issue.setStatus("IGNORED".equalsIgnoreCase(resolution) ? "IGNORED" : "FIXED");
        issue.setClosedAt(LocalDateTime.now());
        issueMapper.updateById(issue);
    }

    // ---------- 内部 ----------

    /** 记 issue（同 type+detail 已有 OPEN 的不重复记）；返回是否新增 */
    private boolean addIssue(List<LintIssueDO> created, String type, String detail, List<String> pages) {
        Long exists = issueMapper.selectCount(new LambdaQueryWrapper<LintIssueDO>()
                .eq(LintIssueDO::getType, type)
                .eq(LintIssueDO::getDetail, detail)
                .eq(LintIssueDO::getStatus, "OPEN"));
        if (exists != null && exists > 0) {
            return false;
        }
        LintIssueDO issue = new LintIssueDO();
        issue.setType(type);
        issue.setDetail(detail);
        try {
            issue.setPagesJson(MAPPER.writeValueAsString(pages));
        } catch (Exception e) {
            issue.setPagesJson("[]");
        }
        issue.setStatus("OPEN");
        issue.setCreatedAt(LocalDateTime.now());
        issueMapper.insert(issue);
        created.add(issue);
        return true;
    }

    private int llmContradictionCheck(List<PageDO> pages, List<LintIssueDO> created) {
        List<PageDO> targets = pages.stream()
                .filter(p -> "SYNTHESIS".equals(p.getType()))
                .limit(3)
                .toList();
        if (targets.isEmpty()) {
            return 0;
        }
        StringBuilder sb = new StringBuilder("请审校以下知识页面，找出**互相矛盾的结论**或**已被新内容推翻的过期结论**。");
        sb.append("只输出 JSON 数组，元素格式 {\"page\":\"标题\",\"problem\":\"问题描述\"}；没有问题输出 []。\n");
        for (PageDO p : targets) {
            sb.append("\n=== 页面: ").append(p.getTitle()).append(" ===\n")
                    .append(p.getContent(), 0, Math.min(p.getContent().length(), 2000)).append('\n');
        }
        try {
            ChatResponse resp = llm.chat(List.of(
                    Message.system("你是知识库审校员，只输出 JSON。"),
                    Message.user(sb.toString())));
            String text = resp.firstMessage().content();
            String json = text.substring(Math.max(0, text.indexOf('[')),
                    Math.min(text.length(), text.lastIndexOf(']') + 1));
            List<Map<String, String>> findings = MAPPER.readValue(json,
                    MAPPER.getTypeFactory().constructCollectionType(List.class, Map.class));
            int n = 0;
            for (Map<String, String> f : findings) {
                String page = f.getOrDefault("page", targets.get(0).getTitle());
                String problem = f.getOrDefault("problem", "疑似矛盾/过期");
                if (addIssue(created, "CONTRADICTION", "「" + page + "」" + problem, List.of(page))) {
                    n++;
                }
            }
            return n;
        } catch (Exception e) {
            log.warn("LLM 审校失败（跳过，不影响机械校验）: {}", e.getMessage());
            return 0;
        }
    }

    private String titleOf(Long pageId, Map<String, PageDO> byTitle) {
        return byTitle.values().stream()
                .filter(p -> p.getId().equals(pageId))
                .map(PageDO::getTitle)
                .findFirst()
                .orElse("(id=" + pageId + ")");
    }
}
