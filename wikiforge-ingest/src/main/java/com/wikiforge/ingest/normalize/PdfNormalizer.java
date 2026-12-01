package com.wikiforge.ingest.normalize;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.util.Map;

/**
 * PDF 文本抽取（PDFBox）。扫描版 PDF 抽不出文字（走图片/视觉路线）。
 * 页码信息保留在 metadata（页数），后续取证引用可扩展为按页切分。
 */
public class PdfNormalizer implements DocumentNormalizer {

    @Override
    public boolean supports(String fileName) {
        return fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf");
    }

    @Override
    public NormalizedDoc normalize(String fileName, byte[] content) {
        try (PDDocument doc = Loader.loadPDF(content)) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(doc);
            if (text == null || text.isBlank()) {
                throw new IllegalStateException("PDF 没有抽出文本（可能是扫描版）：请改用截图/视觉路线或先 OCR");
            }
            return new NormalizedDoc(MdTxtNormalizer.stripExt(fileName), text, fileName,
                    Map.of("format", "pdf", "pages", doc.getNumberOfPages(), "chars", text.length()));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("PDF 解析失败: " + e.getMessage(), e);
        }
    }
}
