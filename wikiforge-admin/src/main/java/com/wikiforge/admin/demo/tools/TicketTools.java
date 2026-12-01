package com.wikiforge.admin.demo.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.engine.tool.Tool;
import com.wikiforge.engine.tool.ToolPermission;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 业务域演示工具（IT 工单 + 资产台账），内存 mock。
 * 从 mini-agent 移植，升级点：① 权限/幂等显式声明（引擎据此拦截/重试）
 * ② 参数解析带校验。阶段 3 后这批工具会换成对 Java 服务的 MCP 远程调用——签名不变。
 */
public final class TicketTools {

    private static final Map<String, Object> TICKETS = new LinkedHashMap<>();
    private static final Map<String, Object> ASSETS = new LinkedHashMap<>();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static {
        // 1024 故意做成"已超时"，方便演示"查进度 → 超时 → 升级"的两连工具调用
        TICKETS.put("1024", Map.of("id", 1024, "title", "A 设备温度报警", "severity", "P2",
                "status", "处理中", "assignee", "张工", "created", "2026-11-18 09:30",
                "sla_hours", 48, "elapsed_hours", 72, "overdue", true));
        TICKETS.put("1025", Map.of("id", 1025, "title", "B 交换机端口闪断", "severity", "P3",
                "status", "已解决", "assignee", "李工", "created", "2026-11-15 14:02",
                "sla_hours", 72, "elapsed_hours", 30, "overdue", false));
        ASSETS.put("A-01", Map.of("id", "A-01", "name", "A 设备", "type", "服务器",
                "location", "机房 3 / 机柜 12", "owner", "李工", "warranty", "2027-06"));
    }

    /** 查询工单（读操作） */
    public static class QueryTicketTool implements Tool {
        @Override
        public String name() {
            return "query_ticket";
        }

        @Override
        public String description() {
            return "根据工单 ID 查询工单详情（工单号为数字字符串，如 1024）";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of("ticket_id", Map.of("type", "string", "description", "工单号")),
                    "required", new String[]{"ticket_id"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.READ;
        }

        @Override
        public boolean idempotent() {
            return true;
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            String id = JsonArgs.require(argumentsJson, "ticket_id");
            Object ticket = TICKETS.get(id);
            return MAPPER.writeValueAsString(ticket != null
                    ? ticket
                    : Map.of("error", "工单 " + id + " 不存在", "known_ids", TICKETS.keySet()));
        }
    }

    /** 创建工单（写操作——引擎会强制走人工确认门） */
    public static class CreateTicketTool implements Tool {
        @Override
        public String name() {
            return "create_ticket";
        }

        @Override
        public String description() {
            return "创建一张新的故障工单。写操作：执行需要人工确认";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of(
                            "title", Map.of("type", "string", "description", "工单标题"),
                            "severity", Map.of("type", "string", "description", "优先级：P1/P2/P3/P4")),
                    "required", new String[]{"title", "severity"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.WRITE_NEEDS_APPROVAL;
        }

        @Override
        public boolean idempotent() {
            return false; // 重复调用会产生重复单——重试策略必须知道这一点
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            String title = JsonArgs.require(argumentsJson, "title");
            String severity = JsonArgs.require(argumentsJson, "severity");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", 1026);
            result.put("title", title);
            result.put("severity", severity);
            result.put("status", "已创建（mock 落库）");
            return MAPPER.writeValueAsString(result);
        }
    }

    /** 查询资产（读操作） */
    public static class GetAssetTool implements Tool {
        @Override
        public String name() {
            return "get_asset";
        }

        @Override
        public String description() {
            return "根据资产编号查询资产台账信息（如 A-01）";
        }

        @Override
        public Map<String, Object> parametersSchema() {
            return Map.of("type", "object",
                    "properties", Map.of("asset_id", Map.of("type", "string", "description", "资产编号")),
                    "required", new String[]{"asset_id"});
        }

        @Override
        public ToolPermission permission() {
            return ToolPermission.READ;
        }

        @Override
        public boolean idempotent() {
            return true;
        }

        @Override
        public String execute(String argumentsJson) throws Exception {
            String id = JsonArgs.require(argumentsJson, "asset_id");
            Object asset = ASSETS.get(id);
            return MAPPER.writeValueAsString(asset != null
                    ? asset
                    : Map.of("error", "资产 " + id + " 不存在", "known_ids", ASSETS.keySet()));
        }
    }

    private TicketTools() {
    }
}
