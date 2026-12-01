package com.wikiforge.kernel.model;

/** 知识页四类型（Karpathy 三层结构里的 wiki 层细分），目录名对应 wiki/{dir}/ */
public enum PageType {
    SOURCE("sources"),
    ENTITY("entities"),
    CONCEPT("concepts"),
    SYNTHESIS("synthesis");

    private final String dir;

    PageType(String dir) {
        this.dir = dir;
    }

    public String dir() {
        return dir;
    }

    public static PageType fromName(String name) {
        try {
            return valueOf(name.trim().toUpperCase());
        } catch (Exception e) {
            throw new IllegalArgumentException("非法页面类型: " + name + "（可选 SOURCE/ENTITY/CONCEPT/SYNTHESIS）");
        }
    }
}
