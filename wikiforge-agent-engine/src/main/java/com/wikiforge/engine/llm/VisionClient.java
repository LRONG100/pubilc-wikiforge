package com.wikiforge.engine.llm;

/**
 * 多模态（图片输入）客户端抽象：把"图"读成文字，让编译环节仍然只吃文本。
 * 与 LlmClient 分开：协议消息结构不同（content 是数组），且很多供应商不支持视觉。
 */
public interface VisionClient {

    /** 让模型"看图说话"：返回图片内容的文字化描述（转写/说明） */
    String describeImage(byte[] imageBytes, String mimeType, String instruction);
}
