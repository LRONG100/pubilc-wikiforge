package com.wikiforge.query;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.engine.core.AgentLoop;
import com.wikiforge.engine.core.AgentLoopConfig;
import com.wikiforge.engine.core.AgentRequest;
import com.wikiforge.engine.core.AgentResult;
import com.wikiforge.engine.core.AgentStatus;
import com.wikiforge.engine.core.ApprovalHandler;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.tool.ToolRegistry;
import com.wikiforge.engine.trace.TraceEvent;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.query.search.SearchService;
import com.wikiforge.query.store.QueryLogDO;
import com.wikiforge.query.store.QueryLogMapper;
import com.wikiforge.query.tools.WikiQueryTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 问答编排 ★——"定位→精读→引用式回答"跑在手写 AgentLoop 上（第三种运行时）。
 * 引用链路：工具约束模型只能引用读过的页面；回答里的 [[引用]] 与读过的页面求交 = 可信引用清单。
 */
@Service
public class QueryService {

    private static final Logger log = LoggerFactory.getLogger(QueryService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern CITATION = Pattern.compile("\\[\\[([^\\]|]+?)(?:\\|[^\\]]+)?\\]\\]");

    private final LlmClient llm;
    private final SearchService searchService;
    private final PageService pageService;
    private final QueryLogMapper logMapper;

    public QueryService(LlmClient llm, SearchService searchService, PageService pageService,
                        QueryLogMapper logMapper) {
        this.llm = llm;
        this.searchService = searchService;
        this.pageService = pageService;
        this.logMapper = logMapper;
    }

    public record QueryResponse(String answer, List<String> citedPages, List<String> readPages,
                                String status, int iterations, long totalTokens, List<TraceEvent> trace) {
    }

    /** 提问：AgentLoop + wiki_search/wiki_read 工具 + query Skill */
    public QueryResponse ask(String question) {
        ToolRegistry registry = new ToolRegistry()
                .register(new WikiQueryTools.WikiSearchTool(searchService))
                .register(new WikiQueryTools.WikiReadTool(pageService));
        AgentLoop loop = new AgentLoop(llm, registry,
                new AgentLoopConfig(10, Duration.ofMinutes(3), 150_000), ApprovalHandler.autoApprove());
        AgentResult result = loop.run(new AgentRequest(loadSkill(), question));

        String answer = result.answer() == null ? "" : result.answer();
        Set<String> read = extractReadPages(result.messages());
        List<String> cited = extractCited(answer, read);
        logUsage(question, result.status().name(), cited.size(), result.totalUsage().totalTokens());
        return new QueryResponse(answer, cited, List.copyOf(read), result.status().name(),
                result.iterations(), result.totalUsage().totalTokens(), result.trace());
    }

    /** 答案沉淀：把有价值的问答回写成 synthesis 页（知识复利闭环） */
    public long fileback(String question, String answer, String title) {
        String content = "# " + title + "\n\n## 问题\n\n" + question + "\n\n## 结论\n\n" + answer;
        String summary = "问答沉淀：" + (question.length() > 60 ? question.substring(0, 60) + "…" : question);
        var page = pageService.create(title, PageType.SYNTHESIS, content, Map.of("summary", summary));
        return page.page().getId();
    }

    /** 从工具调用记录里提取"真实读过"的页面（wiki_read 的参数） */
    private static Set<String> extractReadPages(List<com.wikiforge.engine.llm.Message> messages) {
        Set<String> read = new LinkedHashSet<>();
        for (com.wikiforge.engine.llm.Message m : messages) {
            if (m.toolCalls() == null) {
                continue;
            }
            for (com.wikiforge.engine.llm.ToolCall call : m.toolCalls()) {
                if ("wiki_read".equals(call.function().name())) {
                    try {
                        String title = MAPPER.readTree(call.function().arguments()).path("title").asText();
                        if (!title.isBlank()) {
                            read.add(title);
                        }
                    } catch (Exception ignore) {
                        // 坏参数忽略
                    }
                }
            }
        }
        return read;
    }

    /** 引用清单 = 回答里的 [[引用]] ∩ 读过的页面（引用必须可追溯） */
    private static List<String> extractCited(String answer, Set<String> read) {
        Set<String> cited = new LinkedHashSet<>();
        Matcher m = CITATION.matcher(answer);
        while (m.find()) {
            String t = m.group(1).trim();
            if (read.contains(t)) {
                cited.add(t);
            }
        }
        return List.copyOf(cited);
    }

    private static String loadSkill() {
        try (InputStream in = QueryService.class.getClassLoader().getResourceAsStream("prompts/query.md")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("query Skill 加载失败", e);
        }
    }

    /** 最近提问（问答框历史） */
    public List<QueryLogDO> recentQuestions() {
        return logMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<QueryLogDO>()
                .orderByDesc(QueryLogDO::getId)
                .last("LIMIT 20"));
    }

    /** 问答用量落账（成本看板数据源）——失败不影响问答本身 */
    private void logUsage(String question, String status, int cited, long tokens) {
        try {
            QueryLogDO row = new QueryLogDO();
            row.setQuestion(question.length() > 500 ? question.substring(0, 500) : question);
            row.setStatus(status);
            row.setCitedCount(cited);
            row.setTokens(tokens);
            row.setCreatedAt(java.time.LocalDateTime.now());
            logMapper.insert(row);
        } catch (Exception e) {
            log.warn("用量记账失败（不影响问答）: {}", e.getMessage());
        }
    }
}
