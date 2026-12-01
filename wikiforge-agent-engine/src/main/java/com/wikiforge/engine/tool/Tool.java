package com.wikiforge.engine.tool;

import com.wikiforge.engine.llm.ToolSpec;

import java.util.Map;

/**
 * 工具抽象：模型"点菜"，工具"做菜"。
 *
 * 三个元数据是引擎的可靠性依据，一个都不能省：
 * - permission：写操作必须过审批门（{@link ToolPermission}）
 * - idempotent：幂等声明——stage-5 的重试策略据此决定"失败能不能重来"
 * - parametersSchema：JSON Schema，写得越准模型调用越对
 *
 * execute 的入参是模型给的 JSON 字符串（协议如此，可能是坏 JSON——
 * 解析失败抛异常即可，引擎会把错误回填给模型让它重试/改口）。
 */
public interface Tool {

    String name();

    String description();

    /** JSON Schema：{"type":"object","properties":{...},"required":[...]} */
    Map<String, Object> parametersSchema();

    ToolPermission permission();

    /** 重复执行是否无副作用 */
    boolean idempotent();

    /** 做菜：返回的结果文本会回填给模型 */
    String execute(String argumentsJson) throws Exception;

    /** 由元数据组装协议层的"菜单" */
    default ToolSpec spec() {
        return ToolSpec.ofFunction(name(), description(), parametersSchema());
    }
}
