package com.wikiforge.engine.tool;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolRegistryTest {

    private static Tool tool(String name) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "d";
            }

            @Override
            public Map<String, Object> parametersSchema() {
                return Map.of("type", "object");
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
            public String execute(String argumentsJson) {
                return "ok";
            }
        };
    }

    @Test
    @DisplayName("注册后可查名、出菜单顺序稳定")
    void register_and_list_specs() {
        ToolRegistry registry = new ToolRegistry().register(tool("a")).register(tool("b"));
        assertThat(registry.names()).containsExactly("a", "b");
        assertThat(registry.specs()).hasSize(2);
        assertThat(registry.find("a")).isPresent();
    }

    @Test
    @DisplayName("工具名重复直接拒绝（防止静默覆盖）")
    void rejects_duplicate_name() {
        ToolRegistry registry = new ToolRegistry().register(tool("a"));
        assertThatThrownBy(() -> registry.register(tool("a")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("a");
    }
}
