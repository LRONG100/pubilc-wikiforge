package com.wikiforge.ingest.normalize;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.util.Map;

/** 网页 / HTML：正文提取（jsoup），配合剪藏场景 */
public class HtmlNormalizer implements DocumentNormalizer {

    @Override
    public boolean supports(String fileName) {
        String n = fileName.toLowerCase(java.util.Locale.ROOT);
        return n.endsWith(".html") || n.endsWith(".htm");
    }

    @Override
    public NormalizedDoc normalize(String fileName, byte[] content) {
        Document doc = Jsoup.parse(new String(content, java.nio.charset.StandardCharsets.UTF_8));
        doc.select("script,style,noscript").remove();
        String title = doc.title();
        String body = doc.body() != null ? doc.body().wholeText() : "";
        String md = "# " + (title.isBlank() ? fileName : title) + "\n\n" + body.strip();
        return new NormalizedDoc(title.isBlank() ? MdTxtNormalizer.stripExt(fileName) : title,
                md, fileName, Map.of("format", "html", "chars", md.length()));
    }
}
