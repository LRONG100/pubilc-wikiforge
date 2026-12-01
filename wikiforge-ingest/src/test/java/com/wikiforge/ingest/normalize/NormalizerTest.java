package com.wikiforge.ingest.normalize;

import com.wikiforge.engine.llm.VisionClient;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NormalizerTest {

    private final VisionClient fakeVision = (bytes, mime, instruction) -> "图中是一张架构图，包含三个模块。";

    private NormalizerRegistry registry() {
        return new NormalizerRegistry(fakeVision);
    }

    @Test
    @DisplayName("md/txt 直通")
    void md_passthrough() {
        NormalizedDoc doc = registry().normalize("笔记.md", "# 标题\n内容".getBytes(StandardCharsets.UTF_8));
        assertThat(doc.markdown()).contains("# 标题");
        assertThat(doc.title()).isEqualTo("笔记");
    }

    @Test
    @DisplayName("PDF 抽取文本（用 PDFBox 现做一份）")
    void pdf_extraction() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument pdf = new PDDocument()) {
            PDPage page = new PDPage();
            pdf.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(pdf, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Hello WikiForge PDF");
                cs.endText();
            }
            pdf.save(out);
        }
        NormalizedDoc doc = registry().normalize("测试.pdf", out.toByteArray());
        assertThat(doc.markdown()).contains("Hello WikiForge PDF");
        assertThat(doc.metadata().get("pages")).isEqualTo(1);
    }

    @Test
    @DisplayName("docx 抽取段落（用 POI 现做一份）")
    void docx_extraction() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph h = doc.createParagraph();
            h.setSpacingAfter(0);
            XWPFParagraph p = doc.createParagraph();
            p.createRun().setText("这是正文段落");
            doc.write(out);
        }
        NormalizedDoc doc = registry().normalize("方案.docx", out.toByteArray());
        assertThat(doc.markdown()).contains("这是正文段落");
    }

    @Test
    @DisplayName("HTML 正文提取，脚本样式剔除")
    void html_extraction() {
        String html = "<html><head><title>页面标题</title><style>.a{}</style></head>"
                + "<body><script>evil()</script><p>正文内容</p></body></html>";
        NormalizedDoc doc = registry().normalize("page.html", html.getBytes(StandardCharsets.UTF_8));
        assertThat(doc.markdown()).contains("正文内容").doesNotContain("evil");
    }

    @Test
    @DisplayName("图片走视觉转写")
    void image_via_vision() {
        NormalizedDoc doc = registry().normalize("截图.png", new byte[]{1, 2, 3});
        assertThat(doc.markdown()).contains("架构图");
    }

    @Test
    @DisplayName("未知格式给出清晰错误")
    void unsupported_format() {
        assertThatThrownBy(() -> registry().normalize("x.zip", new byte[]{1}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("暂不支持");
    }
}
