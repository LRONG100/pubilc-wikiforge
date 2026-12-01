package com.wikiforge.kernel.md;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * markdown frontmatter（YAML 元数据区）的解析与生成。
 * 格式：文件开头 --- 包围的 YAML，之后是正文。
 */
public final class Frontmatter {

    private Frontmatter() {
    }

    public record Parsed(Map<String, Object> frontmatter, String body) {
    }

    /** 解析：没有 frontmatter 的文件 → 空 map + 全文作正文 */
    @SuppressWarnings("unchecked")
    public static Parsed parse(String markdown) {
        String text = markdown == null ? "" : markdown;
        String[] lines = text.split("\n", -1);
        if (lines.length == 0 || !lines[0].trim().equals("---")) {
            return new Parsed(new LinkedHashMap<>(), text);
        }
        int end = -1;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].trim().equals("---")) {
                end = i;
                break;
            }
        }
        if (end < 0) {
            return new Parsed(new LinkedHashMap<>(), text); // 没闭合，当没有 frontmatter
        }
        String yamlText = String.join("\n", java.util.Arrays.copyOfRange(lines, 1, end));
        Map<String, Object> map = new Yaml().load(yamlText);
        if (map == null) {
            map = new LinkedHashMap<>();
        }
        String body = String.join("\n", java.util.Arrays.copyOfRange(lines, end + 1, lines.length));
        // 去掉正文开头的空行（--- 后惯例空一行）
        body = body.replaceFirst("^\n+", "\n");
        return new Parsed(new LinkedHashMap<>(map), body.startsWith("\n") ? body.substring(1) : body);
    }

    /** 生成：稳定顺序（LinkedHashMap），值只用 String/List/数字（避免 YAML 类型标签） */
    public static String render(Map<String, Object> frontmatter, String body) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        String yaml = new Yaml(options).dump(new LinkedHashMap<>(frontmatter));
        return "---\n" + yaml + "---\n\n" + (body == null ? "" : body);
    }
}
