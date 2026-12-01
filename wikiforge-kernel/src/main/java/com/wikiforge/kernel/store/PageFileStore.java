package com.wikiforge.kernel.store;

import com.wikiforge.kernel.model.PageType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Markdown 真相源的文件存储：wiki/{type目录}/{标题}.md
 * 只做读写两件事，不做业务判断——一致性策略在 PageService 里。
 */
@Component
public class PageFileStore {

    private final Path root;

    public PageFileStore(@Value("${wiki.root:./data/wiki}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public Path pathFor(PageType type, String title) {
        return root.resolve(type.dir()).resolve(sanitize(title) + ".md");
    }

    /** 写真相源（UTF-8）。调用方约定：先写文件、再写 DB 镜像 */
    public void write(PageType type, String title, String markdown) {
        try {
            Path path = pathFor(type, title);
            Files.createDirectories(path.getParent());
            Files.writeString(path, markdown, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("写入知识页文件失败: " + title, e);
        }
    }

    public String read(PageType type, String title) {
        try {
            return Files.readString(pathFor(type, title), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取知识页文件失败: " + title, e);
        }
    }

    public boolean exists(PageType type, String title) {
        return Files.exists(pathFor(type, title));
    }

    /** 列出某类型目录下全部 markdown 文件（镜像重建用） */
    public java.util.List<Path> listMarkdown(PageType type) {
        try {
            Path dir = root.resolve(type.dir());
            if (!Files.isDirectory(dir)) {
                return java.util.List.of();
            }
            try (var stream = Files.list(dir)) {
                return stream.filter(p -> p.toString().endsWith(".md")).toList();
            }
        } catch (IOException e) {
            throw new IllegalStateException("目录扫描失败: " + type.dir(), e);
        }
    }

    /** 删除页 = 移入回收站（可反悔、可审计，不做物理消灭） */
    public Path moveToTrash(PageType type, String title) {
        try {
            Path from = pathFor(type, title);
            Path trash = root.resolve(".trash");
            Files.createDirectories(trash);
            Path to = trash.resolve(sanitize(title) + "-" + System.currentTimeMillis() + ".md");
            if (Files.exists(from)) {
                Files.move(from, to);
            }
            return to;
        } catch (IOException e) {
            throw new IllegalStateException("移入回收站失败: " + title, e);
        }
    }

    public Path root() {
        return root;
    }

    /** 写 wiki 根目录的系统文件（index.md / log.md） */
    public void writeRoot(String name, String content) {
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve(name), content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("写入 wiki 根文件失败: " + name, e);
        }
    }

    public String readRootIfExists(String name) {
        try {
            Path p = root.resolve(name);
            return Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            throw new IllegalStateException("读取 wiki 根文件失败: " + name, e);
        }
    }

    /** 文件名安全化：Windows 非法字符替换为 _（中文保留） */
    static String sanitize(String title) {
        return title.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
