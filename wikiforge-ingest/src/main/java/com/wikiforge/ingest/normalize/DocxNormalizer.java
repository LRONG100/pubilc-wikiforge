package com.wikiforge.ingest.normalize;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;

import java.io.ByteArrayInputStream;
import java.util.Map;

/**
 * Word (.docx) 抽取：标题层级 + 段落。
 * 复杂排版/嵌入图片有限——正文内容为先，这是"能消化"与"完美还原"的取舍。
 */
public class DocxNormalizer implements DocumentNormalizer {

    @Override
    public boolean supports(String fileName) {
        return fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".docx");
    }

    @Override
    public NormalizedDoc normalize(String fileName, byte[] content) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(content))) {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs()) {
                String text = p.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                int style = p.getStyle() != null && p.getStyle().startsWith("Heading")
                        ? parseInt(p.getStyle()) : 0;
                if (style > 0) {
                    sb.append("#".repeat(Math.min(style, 6))).append(' ');
                }
                sb.append(text).append('\n');
            }
            String md = sb.toString();
            return new NormalizedDoc(MdTxtNormalizer.stripExt(fileName), md, fileName,
                    Map.of("format", "docx", "chars", md.length()));
        } catch (Exception e) {
            throw new IllegalStateException("docx 解析失败: " + e.getMessage(), e);
        }
    }

    private static int parseInt(String style) {
        try {
            return Integer.parseInt(style.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
