package com.wikiforge.kernel.md;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WikilinksTest {

    @Test
    @DisplayName("提取 [[目标]] 与 [[目标|别名]]，去重保序")
    void extracts_targets() {
        String body = "结论见 [[温度类故障模式]] 和 [[A设备]]，别名写法 [[A设备|主设备]]，重复 [[A设备]]。";
        assertThat(Wikilinks.extract(body))
                .containsExactly("温度类故障模式", "A设备");
    }

    @Test
    @DisplayName("空正文与无链接返回空列表")
    void empty_cases() {
        assertThat(Wikilinks.extract(null)).isEmpty();
        assertThat(Wikilinks.extract("没有链接")).isEmpty();
    }
}
