package com.wikiforge.kernel.md;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [[wikilink]] 双链提取。支持 [[目标]] 和 [[目标|显示别名]] 两种写法。
 * 提取的是**目标标题**（去空格、去重、保持出现顺序）。
 */
public final class Wikilinks {

    private static final Pattern LINK = Pattern.compile("\\[\\[([^\\]|]+?)(?:\\|[^\\]]+)?\\]\\]");

    private Wikilinks() {
    }

    public static List<String> extract(String body) {
        if (body == null || body.isBlank()) {
            return List.of();
        }
        Set<String> targets = new LinkedHashSet<>();
        Matcher m = LINK.matcher(body);
        while (m.find()) {
            String target = m.group(1).trim();
            if (!target.isEmpty()) {
                targets.add(target);
            }
        }
        return new ArrayList<>(targets);
    }
}
