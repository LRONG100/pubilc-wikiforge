package com.wikiforge.kernel.diff;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.Patch;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * 版本 diff（unified 格式，git 同款观感）。
 * 每次发布把"相对上一版的 diff"存进 page_version——审计和展示都靠它。
 */
@Service
public class DiffService {

    public String unifiedDiff(String oldText, String newText, String oldLabel, String newLabel) {
        List<String> a = split(oldText);
        List<String> b = split(newText);
        Patch<String> patch = DiffUtils.diff(a, b);
        List<String> lines = UnifiedDiffUtils.generateUnifiedDiff(oldLabel, newLabel, a, patch, 3);
        return String.join("\n", lines);
    }

    private static List<String> split(String text) {
        String t = text == null ? "" : text;
        return Arrays.asList(t.split("\n", -1));
    }
}
