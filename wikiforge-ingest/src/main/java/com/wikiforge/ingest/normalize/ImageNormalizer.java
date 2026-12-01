package com.wikiforge.ingest.normalize;

import com.wikiforge.engine.llm.VisionClient;

import java.util.Locale;
import java.util.Map;

/**
 * 截图/图片：LLM 视觉"读图"→ 文字化描述进编译，原图信息记入 metadata。
 * 若模型不支持视觉输入，抛出带清晰指引的异常（换多模态模型或启用 OCR 兜底）。
 */
public class ImageNormalizer implements DocumentNormalizer {

    private final VisionClient visionClient;

    public ImageNormalizer(VisionClient visionClient) {
        this.visionClient = visionClient;
    }

    @Override
    public boolean supports(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif") || n.endsWith(".webp");
    }

    @Override
    public NormalizedDoc normalize(String fileName, byte[] content) {
        String mime = fileName.toLowerCase(Locale.ROOT).endsWith(".png") ? "image/png" : "image/jpeg";
        String transcript = visionClient.describeImage(content, mime,
                "这是一份要归档进知识库的资料截图。请完整转写图中的文字内容，并用简短的话描述图示/图表含义。只输出转写与描述，不要评论。");
        String md = "# 图片资料转写：" + fileName + "\n\n" + transcript;
        return new NormalizedDoc(MdTxtNormalizer.stripExt(fileName), md, fileName,
                Map.of("format", "image", "vision", true, "bytes", content.length));
    }
}
