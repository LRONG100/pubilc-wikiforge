package com.wikiforge.kernel.diff;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiffServiceTest {

    @Test
    @DisplayName("unified diff：能看到 - 旧行 / + 新行")
    void produces_unified_diff() {
        String diff = new DiffService().unifiedDiff("第一行\n第二行\n第三行", "第一行\n新第二行\n第三行", "v1", "v2");

        assertThat(diff).contains("--- v1").contains("+++ v2");
        assertThat(diff).contains("-第二行").contains("+新第二行");
    }

    @Test
    @DisplayName("相同内容 diff 为空")
    void empty_when_same() {
        assertThat(new DiffService().unifiedDiff("一样", "一样", "a", "b")).isEmpty();
    }
}
