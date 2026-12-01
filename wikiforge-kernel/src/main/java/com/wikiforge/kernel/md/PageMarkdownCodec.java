package com.wikiforge.kernel.md;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wikiforge.kernel.model.PageDO;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * PageDO ↔ markdown 文件 的双向编解码。
 * 文件格式 = frontmatter（title/type/version/updated + 扩展字段）+ 正文。
 */
public final class PageMarkdownCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PageMarkdownCodec() {
    }

    public static String toMarkdown(PageDO page) {
        Map<String, Object> fm = new LinkedHashMap<>();
        fm.put("title", page.getTitle());
        fm.put("type", page.getType());
        fm.put("version", page.getVersion());
        if (page.getUpdatedAt() != null) {
            fm.put("updated", page.getUpdatedAt().toLocalDate().toString());
        }
        // 扩展字段（tags/sources 等）——不覆盖上面的保留键
        Map<String, Object> extras = parseExtras(page.getFrontmatterJson());
        for (Map.Entry<String, Object> e : extras.entrySet()) {
            fm.putIfAbsent(e.getKey(), e.getValue());
        }
        return Frontmatter.render(fm, page.getContent());
    }

    /** 从 markdown 解析出 PageDO 雏形（id/时间戳由 DB 侧维护） */
    public static PageDO fromMarkdown(String markdown) {
        Frontmatter.Parsed parsed = Frontmatter.parse(markdown);
        PageDO page = new PageDO();
        page.setTitle(str(parsed.frontmatter().get("title")));
        page.setType(str(parsed.frontmatter().get("type")));
        page.setContent(parsed.body());
        // 保留键之外的字段存回扩展区
        Map<String, Object> extras = new LinkedHashMap<>(parsed.frontmatter());
        extras.keySet().removeAll(java.util.Set.of("title", "type", "version", "updated"));
        try {
            page.setFrontmatterJson(extras.isEmpty() ? null : MAPPER.writeValueAsString(extras));
        } catch (Exception e) {
            throw new IllegalStateException("frontmatter 扩展字段序列化失败", e);
        }
        return page;
    }

    public static Map<String, Object> parseExtras(String frontmatterJson) {
        if (frontmatterJson == null || frontmatterJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = MAPPER.readValue(frontmatterJson, Map.class);
            return new LinkedHashMap<>(map);
        } catch (Exception e) {
            throw new IllegalStateException("frontmatter 扩展字段解析失败: " + frontmatterJson, e);
        }
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
