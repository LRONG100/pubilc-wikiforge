package com.wikiforge.admin.web;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wikiforge.common.api.Result;
import com.wikiforge.ingest.store.IngestTaskDO;
import com.wikiforge.ingest.store.IngestTaskMapper;
import com.wikiforge.query.store.QueryLogDO;
import com.wikiforge.query.store.QueryLogMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 成本看板：token 花在哪、任务什么状态、问答多少次——"这笔钱花得明白" */
@RestController
@RequestMapping("/api/ops")
public class OpsController {

    private final IngestTaskMapper taskMapper;
    private final QueryLogMapper queryLogMapper;

    public OpsController(IngestTaskMapper taskMapper, QueryLogMapper queryLogMapper) {
        this.taskMapper = taskMapper;
        this.queryLogMapper = queryLogMapper;
    }

    @GetMapping("/costs")
    public Result<Map<String, Object>> costs() {
        Map<String, Object> out = new LinkedHashMap<>();

        var tasks = taskMapper.selectList(null);
        long ingestTokens = tasks.stream().mapToLong(t -> t.getTotalTokens() == null ? 0 : t.getTotalTokens()).sum();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (IngestTaskDO t : tasks) {
            byStatus.merge(t.getStatus(), 1L, Long::sum);
        }
        out.put("ingest", Map.of("tasks", tasks.size(), "totalTokens", ingestTokens, "byStatus", byStatus));

        var queries = queryLogMapper.selectList(null);
        long queryTokens = queries.stream().mapToLong(QueryLogDO::getTokens).sum();
        out.put("query", Map.of("asks", queries.size(), "totalTokens", queryTokens,
                "avgCited", queries.isEmpty() ? 0
                        : queries.stream().mapToInt(QueryLogDO::getCitedCount).average().orElse(0)));

        out.put("totalTokens", ingestTokens + queryTokens);
        return Result.ok(out);
    }
}
