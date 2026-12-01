package com.wikiforge.engine.tool;

import com.wikiforge.engine.llm.ToolSpec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 工具箱：注册、查名、出菜单。
 * 用 LinkedHashMap 保住注册顺序——菜单顺序稳定，提示词才稳定（省 token 也省意外）。
 */
public class ToolRegistry {

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public ToolRegistry register(Tool tool) {
        String name = tool.name();
        if (tools.containsKey(name)) {
            throw new IllegalArgumentException("工具名重复：" + name);
        }
        tools.put(name, tool);
        return this;
    }

    public Optional<Tool> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    /** 出"菜单"：发给模型的 ToolSpec 列表 */
    public List<ToolSpec> specs() {
        List<ToolSpec> list = new ArrayList<>();
        for (Tool t : tools.values()) {
            list.add(t.spec());
        }
        return list;
    }

    public Collection<Tool> all() {
        return tools.values();
    }

    public List<String> names() {
        return new ArrayList<>(tools.keySet());
    }

    public int size() {
        return tools.size();
    }
}
