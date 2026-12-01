package com.wikiforge.ingest;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.common.api.BizException;
import com.wikiforge.engine.core.AgentLoop;
import com.wikiforge.engine.core.AgentLoopConfig;
import com.wikiforge.engine.core.AgentRequest;
import com.wikiforge.engine.core.AgentResult;
import com.wikiforge.engine.core.AgentStatus;
import com.wikiforge.engine.core.ApprovalHandler;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.tool.ToolRegistry;
import com.wikiforge.ingest.mq.IngestMessage;
import com.wikiforge.ingest.mq.IngestProducer;
import com.wikiforge.ingest.mq.PagePublishedEvent;
import com.wikiforge.ingest.normalize.NormalizedDoc;
import com.wikiforge.ingest.normalize.NormalizerRegistry;
import com.wikiforge.ingest.store.IngestTaskDO;
import com.wikiforge.ingest.store.IngestTaskMapper;
import com.wikiforge.ingest.tools.IngestTools;
import com.wikiforge.kernel.diff.DiffService;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageDetail;
import com.wikiforge.kernel.service.PageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 编译流水线 ★（阶段 5 异步化版）——三段式：
 *
 *   ① submit（HTTP 线程，秒回）：归一化 → sha 去重 → 建任务(SUBMITTED) → 投 MQ
 *   ② compileTask（MQ 消费者线程，重活）：幂等门 → checkpoint 断点续跑编译 → PLANNED
 *   ③ confirm（HTTP 线程，快）：按暂存计划落库 → index/log → 广播 page.published 事件
 *
 * 可靠性语义：
 * - at-least-once：消息可能重复 → compileTask 的状态门保证零副作用；
 * - checkpoint：每写一页落盘一次，进程被杀从"已暂存页"续跑，不从头烧钱；
 * - 失败/死信：recordFailure 记账，重试到顶标 DLQ（由 consumer 决策）。
 */
@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    public static final int CODE_TASK_NOT_FOUND = 10200;
    public static final int CODE_BAD_STATE = 10201;
    public static final int CODE_COMPILE_FAILED = 10202;
    public static final int CODE_TOO_LARGE = 10203;
    public static final int CODE_NORMALIZE_FAILED = 10204;

    /** 单次编译的正文字数预算（约 2 万字） */
    private static final int MAX_COMPILE_CHARS = 200_000;

    private final LlmClient llm;
    private final NormalizerRegistry normalizers;
    private final IngestTaskMapper taskMapper;
    private final PageService pageService;
    private final DiffService diffService;
    private final WikiIndexService indexService;
    private final IngestProducer producer;
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public IngestService(LlmClient llm, NormalizerRegistry normalizers, IngestTaskMapper taskMapper,
                         PageService pageService, DiffService diffService, WikiIndexService indexService,
                         IngestProducer producer) {
        this.llm = llm;
        this.normalizers = normalizers;
        this.taskMapper = taskMapper;
        this.pageService = pageService;
        this.diffService = diffService;
        this.indexService = indexService;
        this.producer = producer;
    }

    /** checkpoint 的持久化形态（plan_json 里存的就是它） */
    public record CheckpointJson(Map<String, Object> analysis, List<CompilePlan.PageEntry> pages) {
    }

    // ==================== ① 提交（秒回） ====================

    public IngestPlan submitBytes(String fileName, byte[] content) {
        NormalizedDoc doc;
        try {
            doc = normalizers.normalize(fileName, content);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new BizException(CODE_NORMALIZE_FAILED, "资料解析失败：" + e.getMessage());
        }
        return submitMarkdown(doc.sourceName(), doc.markdown());
    }

    public IngestPlan submitMarkdown(String sourceName, String markdown) {
        if (markdown != null && markdown.length() > MAX_COMPILE_CHARS) {
            throw new BizException(CODE_TOO_LARGE, "资料约 " + (markdown.length() / 10000)
                    + " 万字，超出单次编译预算（2 万字）——请按章节拆分后分次喂");
        }
        String sha = sha256(markdown);
        IngestTaskDO cached = taskMapper.selectOne(
                new LambdaQueryWrapper<IngestTaskDO>().eq(IngestTaskDO::getSha256, sha));
        if (cached != null && !"FAILED".equals(cached.getStatus()) && !"DLQ".equals(cached.getStatus())) {
            // 自愈补投：未完成的旧任务（消息丢失/历史孤儿）再投递一次——
            // 这正是 at-least-once 的正确用法：宁可重复投递，消费端幂等兜底（零副作用）
            if ("SUBMITTED".equals(cached.getStatus()) || "COMPILING".equals(cached.getStatus())) {
                log.info("补投未完成任务: taskId={} status={}", cached.getId(), cached.getStatus());
                producer.sendCompileTask(new IngestMessage(cached.getId(), cached.getSourceName()));
            }
            return toPlan(cached, true); // 重复 ingest：零 LLM 成本
        }
        IngestTaskDO task = createTask(sourceName, sha, markdown);
        producer.sendCompileTask(new IngestMessage(task.getId(), sourceName));
        return toPlan(task, false);
    }

    /** 测试 / CLI 的同步便捷：提交后当场编译（不走 MQ） */
    public IngestPlan planSyncBytes(String fileName, byte[] content) {
        IngestPlan submitted = submitBytes(fileName, content);
        return finishSync(submitted);
    }

    public IngestPlan planSyncMarkdown(String sourceName, String markdown) {
        IngestPlan submitted = submitMarkdown(sourceName, markdown);
        return finishSync(submitted);
    }

    private IngestPlan finishSync(IngestPlan submitted) {
        if (submitted.reused() || !"SUBMITTED".equals(submitted.status())) {
            return submitted;
        }
        compileTask(submitted.taskId());
        return get(submitted.taskId());
    }

    // ==================== ② 编译（消费者线程，幂等 + 断点续跑） ====================

    public void compileTask(Long taskId) {
        IngestTaskDO task = mustGet(taskId);
        // 幂等门：只处理 SUBMITTED / COMPILING——重复投递 / 已完成任务零副作用
        if (!"SUBMITTED".equals(task.getStatus()) && !"COMPILING".equals(task.getStatus())) {
            log.info("幂等跳过（状态={}）: taskId={}", task.getStatus(), taskId);
            return;
        }
        // 快速失败：超大文档在编译入口就拦（否则重试 N 次白白烧 LLM 才挂）
        if (task.getSourceMarkdown() != null && task.getSourceMarkdown().length() > MAX_COMPILE_CHARS) {
            task.setStatus("FAILED");
            task.setLastError("资料约 " + (task.getSourceMarkdown().length() / 10000)
                    + " 万字，超出单次编译预算（2 万字）——请拆小后重喂（或删本任务）");
            task.setUpdatedAt(LocalDateTime.now());
            taskMapper.updateById(task);
            return;
        }
        if (!"COMPILING".equals(task.getStatus())) {
            task.setStatus("COMPILING");
            task.setUpdatedAt(LocalDateTime.now());
            taskMapper.updateById(task);
        }

        // 断点续跑：载入已暂存进度（分析 + 已写页）
        CompilePlan plan = loadCheckpoint(task);
        String taskText = buildTaskText(task, plan);

        Runnable checkpoint = () -> saveCheckpoint(task.getId(), plan);
        ToolRegistry registry = new ToolRegistry()
                .register(new IngestTools.SubmitAnalysisTool(plan, checkpoint))
                .register(new IngestTools.WritePageTool(plan, checkpoint));
        AgentLoop loop = new AgentLoop(llm, registry,
                new AgentLoopConfig(25, Duration.ofMinutes(10), 500_000), ApprovalHandler.autoApprove());
        AgentResult result = loop.run(new AgentRequest(SkillPrompts.INGEST_COMPILE, taskText));

        if (result.status() == AgentStatus.FAILED) {
            throw new IllegalStateException("编译失败：" + result.answer());
        }
        if (plan.getPages().isEmpty()) {
            throw new IllegalStateException("编译没有产出任何页面（查看 trace 排查）");
        }

        // 暂存计划定稿：每页附 diff + trace 文本视图（给前端时间线）
        List<IngestPlan.PlannedPage> planned = new ArrayList<>();
        for (CompilePlan.PageEntry e : plan.getPages()) {
            PageDetail current = findByTitle(e.title());
            String before = (current != null) ? current.page().getContent() : "";
            String diff = diffService.unifiedDiff(before, e.content(),
                    current != null ? "当前 v" + current.page().getVersion() : "(新页)", "编译后");
            planned.add(new IngestPlan.PlannedPage(
                    current != null ? "update" : "create",
                    e.title(), e.type(), e.summary(), e.content(), diff));
        }
        String traceText = com.wikiforge.engine.trace.TraceFormatter.toText(result.trace());
        String planJson;
        try {
            // 持久化剥掉结构化 trace（含 Instant、体量大），保留 traceText 文本视图
            planJson = mapper.writeValueAsString(new IngestPlan(taskId, task.getSourceName(), task.getSha256(),
                    "PLANNED", false, plan.getAnalysis(), planned,
                    (long) result.totalUsage().totalTokens(), null, traceText));
        } catch (Exception e) {
            throw new IllegalStateException("编译计划序列化失败", e);
        }
        task.setStatus("PLANNED");
        task.setPlanJson(planJson);
        task.setTotalTokens((long) result.totalUsage().totalTokens());
        task.setLastError(null);
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        log.info("编译完成待确认: taskId={} pages={} tokens={}", taskId, planned.size(), task.getTotalTokens());
    }

    /** 任务列表（管理台用）：最近 50 条 */
    public List<IngestPlan> list() {
        return taskMapper.selectList(new LambdaQueryWrapper<IngestTaskDO>()
                        .orderByDesc(IngestTaskDO::getCreatedAt)
                        .last("LIMIT 50")).stream()
                .map(t -> toPlan(t, false))
                .toList();
    }

    /** 失败记账（consumer 决定重试 or 死信后调用）。返回是否已进死信态 */
    public boolean recordFailure(Long taskId, String error, boolean deadLetter) {
        IngestTaskDO task = mustGet(taskId);
        task.setRetryCount((task.getRetryCount() == null ? 0 : task.getRetryCount()) + 1);
        task.setLastError(error != null && error.length() > 500 ? error.substring(0, 500) : error);
        task.setStatus(deadLetter ? "DLQ" : "COMPILING"); // 非死信=留在 COMPILING 等重投续跑
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        return deadLetter;
    }

    /** 人工从 DLQ/FAILED 拉起重跑（重新入队，断点续跑生效） */
    public IngestPlan retry(Long taskId) {
        IngestTaskDO task = mustGet(taskId);
        if (!"DLQ".equals(task.getStatus()) && !"FAILED".equals(task.getStatus())) {
            throw new BizException(CODE_BAD_STATE, "任务状态是 " + task.getStatus() + "，只有 DLQ/FAILED 可重试");
        }
        task.setStatus("SUBMITTED");
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        producer.sendCompileTask(new IngestMessage(taskId, task.getSourceName()));
        return toPlan(task, false);
    }

    // ==================== ③ 确认 / 拒绝 ====================

    @Transactional
    public IngestPlan confirm(Long taskId) {
        IngestTaskDO task = mustGet(taskId);
        if (!"PLANNED".equals(task.getStatus())) {
            throw new BizException(CODE_BAD_STATE, "任务状态是 " + task.getStatus() + "，只有 PLANNED 可确认");
        }
        IngestPlan plan = parse(task);
        List<String> titles = new ArrayList<>();
        for (IngestPlan.PlannedPage p : plan.pages()) {
            PageDetail current = findByTitle(p.title());
            Map<String, Object> extras = p.summary() == null || p.summary().isBlank()
                    ? Map.of() : Map.of("summary", p.summary());
            if (current == null) {
                pageService.create(p.title(), PageType.fromName(p.type()), p.content(), extras);
            } else {
                pageService.update(current.page().getId(), p.content(), extras,
                        current.page().getVersion(), "ingest:" + taskId);
            }
            titles.add(p.title());
        }
        indexService.rebuildIndex();
        indexService.appendLog("ingest | " + task.getSourceName() + "（" + plan.pages().size() + " 页）");
        task.setStatus("CONFIRMED");
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        // 事件驱动：发布成功广播 page.published（lint/索引/通知订阅它，加消费者不动主链路）
        producer.publishPagePublished(new PagePublishedEvent(taskId, task.getSourceName(), titles, titles.size()));
        return toPlan(task, false);
    }

    public void reject(Long taskId) {
        IngestTaskDO task = mustGet(taskId);
        if (!"PLANNED".equals(task.getStatus())) {
            throw new BizException(CODE_BAD_STATE, "任务状态是 " + task.getStatus() + "，只有 PLANNED 可拒绝");
        }
        task.setStatus("REJECTED");
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
    }

    public IngestPlan get(Long taskId) {
        return toPlan(mustGet(taskId), false);
    }

    // ==================== 内部 ====================

    /** 断点续跑的任务提示：原文 + 现有标题 + 已暂存进度 */
    private String buildTaskText(IngestTaskDO task, CompilePlan plan) {
        String titles = pageService.list(null).stream()
                .map(p -> p.getType() + ": " + p.getTitle())
                .collect(Collectors.joining("\n"));
        StringBuilder sb = new StringBuilder();
        sb.append("【源资料】sourceName=").append(task.getSourceName()).append("\n\n")
                .append(task.getSourceMarkdown() == null ? "" : task.getSourceMarkdown())
                .append("\n\n【现有 wiki 页面标题】（用于判断 create/update 与矛盾标注）\n")
                .append(titles.isBlank() ? "（空）" : titles);
        if (!plan.getPages().isEmpty() || !plan.getAnalysis().isEmpty()) {
            sb.append("\n\n【断点续跑】上次编译中断。已完成：分析=")
                    .append(plan.getAnalysis().isEmpty() ? "无" : "有")
                    .append("；已暂存 ").append(plan.getPages().size()).append(" 页：")
                    .append(plan.getPages().stream().map(CompilePlan.PageEntry::title)
                            .collect(Collectors.joining("、")))
                    .append("\n请从剩余工作继续，**不要重复已暂存的页面**。");
        }
        return sb.toString();
    }

    /** checkpoint 落盘：每次工具产出后调用（进程被杀最多丢最后一步） */
    private void saveCheckpoint(Long taskId, CompilePlan plan) {
        try {
            IngestTaskDO task = new IngestTaskDO();
            task.setId(taskId);
            task.setPlanJson(mapper.writeValueAsString(new CheckpointJson(plan.getAnalysis(), plan.getPages())));
            task.setUpdatedAt(LocalDateTime.now());
            taskMapper.updateById(task);
        } catch (Exception e) {
            log.warn("checkpoint 落盘失败（不影响继续编译）: {}", e.getMessage());
        }
    }

    /** 载入断点：plan_json 里可能是 checkpoint（无 diff）或定稿计划 */
    private CompilePlan loadCheckpoint(IngestTaskDO task) {
        CompilePlan plan = new CompilePlan();
        if (task.getPlanJson() == null || task.getPlanJson().isBlank()) {
            return plan;
        }
        try {
            CheckpointJson cp = mapper.readValue(task.getPlanJson(), CheckpointJson.class);
            if (cp.analysis() != null) {
                plan.setAnalysis(cp.analysis());
            }
            if (cp.pages() != null) {
                cp.pages().forEach(plan::addPage);
            }
        } catch (Exception e) {
            log.warn("checkpoint 解析失败，从头编译: {}", e.getMessage());
        }
        return plan;
    }

    private IngestTaskDO createTask(String sourceName, String sha, String markdown) {
        IngestTaskDO task = new IngestTaskDO();
        task.setSourceName(sourceName);
        task.setSha256(sha);
        task.setStatus("SUBMITTED");
        task.setSourceMarkdown(markdown);
        task.setRetryCount(0);
        task.setTotalTokens(0L);
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(task);
        return task;
    }

    private PageDetail findByTitle(String title) {
        return pageService.list(null).stream()
                .filter(p -> p.getTitle().equals(title))
                .findFirst()
                .map(p -> pageService.detail(p.getId()))
                .orElse(null);
    }

    private IngestTaskDO mustGet(Long id) {
        IngestTaskDO task = taskMapper.selectById(id);
        if (task == null) {
            throw new BizException(CODE_TASK_NOT_FOUND, "编译任务不存在: id=" + id);
        }
        return task;
    }

    private IngestPlan parse(IngestTaskDO task) {
        if (task.getPlanJson() == null || task.getPlanJson().isBlank()) {
            return new IngestPlan(task.getId(), task.getSourceName(), task.getSha256(),
                    task.getStatus(), false, Map.of(), List.of(), task.getTotalTokens(), null, null);
        }
        try {
            return mapper.readValue(task.getPlanJson(), IngestPlan.class);
        } catch (Exception e) {
            throw new IllegalStateException("计划解析失败: task=" + task.getId(), e);
        }
    }

    private IngestPlan toPlan(IngestTaskDO task, boolean reused) {
        IngestPlan p = parse(task);
        // 身份字段以任务表为准（编译中 checkpoint 的 JSON 里没有 sourceName/sha256）
        return new IngestPlan(task.getId(), task.getSourceName(), task.getSha256(), task.getStatus(),
                reused, p.analysis(), p.pages(), task.getTotalTokens(), p.trace(), p.traceText());
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("sha256 计算失败", e);
        }
    }
}
