package com.wikiforge.kernel.service;

import java.util.List;

/** 知识图谱数据（前端 ECharts 消费） */
public record PageGraph(List<Node> nodes, List<Edge> edges) {

    public record Node(long id, String title, String type) {
    }

    public record Edge(long source, String targetTitle) {
    }
}
