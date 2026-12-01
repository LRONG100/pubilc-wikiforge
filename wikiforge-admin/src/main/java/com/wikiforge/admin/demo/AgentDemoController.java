package com.wikiforge.admin.demo;

import com.wikiforge.admin.demo.tools.TicketTools;
import com.wikiforge.common.api.BizException;
import com.wikiforge.common.api.ErrorCode;
import com.wikiforge.common.api.Result;
import com.wikiforge.engine.core.AgentLoop;
import com.wikiforge.engine.core.AgentLoopConfig;
import com.wikiforge.engine.core.AgentRequest;
import com.wikiforge.engine.core.AgentResult;
import com.wikiforge.engine.core.ApprovalHandler;
import com.wikiforge.engine.llm.LlmClient;
import com.wikiforge.engine.tool.ToolRegistry;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 演示入口：POST 一个任务 → AgentLoop 跑完整链路 → 返回结果 + trace。
 * 这是"引擎 + 工具 + prompt 三件组装成应用"的最小样板——stage-4 的 ingest 也是这么组装的。
 */
@RestController
@RequestMapping("/api/demo")
public class AgentDemoController {

    /** 人格（业务 prompt）在组装层，引擎不认识它——"一套 loop，多种运行时"的关键 */
    private static final String SYSTEM_PROMPT = """
            你是「运维小助」，一个 IT 运维领域的 Agent，负责工单与资产台账管理。
            - 回答用户问题时，优先使用工具查询真实数据，不要凭空编造工单或资产信息。
            - 创建工单属于写操作，需要人工确认；如果执行被拒绝，如实告知用户。
            - 需要多步操作时一步一步来：先查清楚，再行动。""";

    private final LlmClient llmClient;

    public AgentDemoController(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    public record DemoRequest(String task, Boolean denyWrites) {
        public boolean denyWritesEnabled() {
            return Boolean.TRUE.equals(denyWrites);
        }
    }

    @PostMapping("/agent")
    public Result<AgentResult> run(@RequestBody DemoRequest request) {
        if (request == null || request.task() == null || request.task().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST);
        }
        ToolRegistry registry = new ToolRegistry()
                .register(new TicketTools.QueryTicketTool())
                .register(new TicketTools.CreateTicketTool())
                .register(new TicketTools.GetAssetTool());

        AgentLoop loop = new AgentLoop(llmClient, registry, AgentLoopConfig.defaults(),
                request.denyWritesEnabled()
                        ? ApprovalHandler.denyWrites()
                        : ApprovalHandler.autoApprove());

        return Result.ok(loop.run(new AgentRequest(SYSTEM_PROMPT, request.task())));
    }
}
