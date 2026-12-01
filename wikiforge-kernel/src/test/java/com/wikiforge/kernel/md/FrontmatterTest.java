package com.wikiforge.kernel.md;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FrontmatterTest {

    @Test
    @DisplayName("往返：render → parse 还原 map 与正文")
    void round_trip() {
        Map<String, Object> fm = new LinkedHashMap<>();
        fm.put("title", "A设备");
        fm.put("tags", List.of("设备", "温度"));
        String md = Frontmatter.render(fm, "# 正文\n\n内容");

        Frontmatter.Parsed parsed = Frontmatter.parse(md);

        assertThat(parsed.frontmatter().get("title")).isEqualTo("A设备");
        assertThat(parsed.frontmatter().get("tags")).isEqualTo(List.of("设备", "温度"));
        assertThat(parsed.body()).isEqualTo("# 正文\n\n内容");
    }

    @Test
    @DisplayName("没有 frontmatter 的普通 markdown：整篇当正文")
    void without_frontmatter() {
        Frontmatter.Parsed parsed = Frontmatter.parse("# 标题\n内容");
        assertThat(parsed.frontmatter()).isEmpty();
        assertThat(parsed.body()).isEqualTo("# 标题\n内容");
    }

    @Test
    @DisplayName("frontmatter 未闭合：不当成元数据，整篇是正文")
    void unclosed_frontmatter() {
        Frontmatter.Parsed parsed = Frontmatter.parse("---\ntitle: x\n没有闭合");
        assertThat(parsed.frontmatter()).isEmpty();
        assertThat(parsed.body()).contains("没有闭合");
    }
}
