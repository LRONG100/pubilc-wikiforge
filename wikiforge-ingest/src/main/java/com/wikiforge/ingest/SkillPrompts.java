package com.wikiforge.ingest;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Skill 提示词加载器（渐进披露的种子：启动只加载这一份编译手册） */
public final class SkillPrompts {

    /** 编译手册：两步 CoT 纪律 + 页面模板 + 矛盾显式标注铁律 */
    public static final String INGEST_COMPILE = load("prompts/ingest-compile.md");

    private SkillPrompts() {
    }

    private static String load(String path) {
        try (InputStream in = SkillPrompts.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Skill 资源缺失: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Skill 加载失败: " + path, e);
        }
    }
}
