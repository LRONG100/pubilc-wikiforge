package com.wikiforge.ingest.normalize;

import com.wikiforge.engine.llm.VisionClient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 归一化器注册表：按扩展名挑实现。新格式 = 加一个 DocumentNormalizer Bean/实例 */
@Component
public class NormalizerRegistry {

    private final List<DocumentNormalizer> normalizers = new ArrayList<>();

    public NormalizerRegistry(VisionClient visionClient) {
        normalizers.add(new MdTxtNormalizer());
        normalizers.add(new PdfNormalizer());
        normalizers.add(new DocxNormalizer());
        normalizers.add(new HtmlNormalizer());
        normalizers.add(new ImageNormalizer(visionClient));
    }

    public NormalizedDoc normalize(String fileName, byte[] content) {
        for (DocumentNormalizer n : normalizers) {
            if (n.supports(fileName)) {
                return n.normalize(fileName, content);
            }
        }
        throw new IllegalArgumentException("暂不支持的文件格式: " + fileName
                + "（支持 md/txt/pdf/docx/html/png/jpg）");
    }
}
