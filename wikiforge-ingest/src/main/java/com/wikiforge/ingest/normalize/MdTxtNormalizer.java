package com.wikiforge.ingest.normalize;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** .md / .txt 直接进（一等公民） */
public class MdTxtNormalizer implements DocumentNormalizer {

    @Override
    public boolean supports(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt");
    }

    @Override
    public NormalizedDoc normalize(String fileName, byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        return new NormalizedDoc(stripExt(fileName), text, fileName,
                Map.of("format", "text", "chars", text.length()));
    }

    static String stripExt(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
