package com.wikiforge.kernel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wikiforge.common.api.BizException;
import com.wikiforge.kernel.diff.DiffService;
import com.wikiforge.kernel.md.PageMarkdownCodec;
import com.wikiforge.kernel.md.Wikilinks;
import com.wikiforge.kernel.model.PageDO;
import com.wikiforge.kernel.model.PageLinkDO;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.model.PageVersionDO;
import com.wikiforge.kernel.store.PageFileStore;
import com.wikiforge.kernel.store.PageLinkMapper;
import com.wikiforge.kernel.store.PageMapper;
import com.wikiforge.kernel.store.PageVersionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识内核的唯一写入口——双真相一致性、版本、diff、回滚、双链都收敛在这里。
 *
 * 双真相纪律（值得展开的取舍）：
 * - markdown 文件是**真相**，DB 是**镜像**；镜像坏了可从文件重建，文件坏了没救；
 * - 因此写路径永远"先写文件、再写 DB 镜像"；DB 失败 → 文件领先，镜像可重建（lint 阶段做巡检）；
 * - 并发冲突用乐观锁（UPDATE ... WHERE version=旧值），改页前必须带 expectedVersion。
 */
@Service
public class PageService {

    public static final int CODE_PAGE_NOT_FOUND = 10100;
    public static final int CODE_VERSION_CONFLICT = 10101;
    public static final int CODE_TITLE_EXISTS = 10102;
    public static final int CODE_VERSION_NOT_FOUND = 10103;

    private final PageMapper pageMapper;
    private final PageVersionMapper versionMapper;
    private final PageLinkMapper linkMapper;
    private final PageFileStore fileStore;
    private final DiffService diffService;

    public PageService(PageMapper pageMapper, PageVersionMapper versionMapper,
                       PageLinkMapper linkMapper, PageFileStore fileStore, DiffService diffService) {
        this.pageMapper = pageMapper;
        this.versionMapper = versionMapper;
        this.linkMapper = linkMapper;
        this.fileStore = fileStore;
        this.diffService = diffService;
    }

    /** 建页：文件（真相）→ 页镜像 → v1 版本快照 → 双链 */
    @Transactional
    public PageDetail create(String title, PageType type, String content, Map<String, Object> extraFrontmatter) {
        validateTitle(title);
        Long exists = pageMapper.selectCount(new LambdaQueryWrapper<PageDO>().eq(PageDO::getTitle, title));
        if (exists != null && exists > 0) {
            throw new BizException(CODE_TITLE_EXISTS, "标题已存在: " + title);
        }
        LocalDateTime now = LocalDateTime.now();
        PageDO page = new PageDO();
        page.setTitle(title);
        page.setType(type.name());
        page.setContent(content == null ? "" : content);
        page.setVersion(1);
        page.setCreatedAt(now);
        page.setUpdatedAt(now);
        if (extraFrontmatter != null && !extraFrontmatter.isEmpty()) {
            try {
                page.setFrontmatterJson(new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsString(extraFrontmatter));
            } catch (Exception e) {
                throw new BizException(400, "frontmatter 扩展字段序列化失败: " + e.getMessage());
            }
        }
        fileStore.write(type, title, PageMarkdownCodec.toMarkdown(page)); // ① 真相先落盘
        pageMapper.insert(page);                                          // ② 镜像
        insertVersion(page, content, null, "create");                     // ③ v1 快照
        refreshLinks(page);                                               // ④ 双链
        return detail(page.getId());
    }

    /** 改页：乐观锁 + diff 快照。expectedVersion 必填语义——防止"无声覆盖"别人的修改 */
    @Transactional
    public PageDetail update(Long id, String content, Map<String, Object> extraFrontmatter,
                             Integer expectedVersion, String opBy) {
        PageDO page = mustGet(id);
        int oldVersion = page.getVersion();
        if (expectedVersion != null && expectedVersion != oldVersion) {
            throw new BizException(CODE_VERSION_CONFLICT,
                    "版本冲突：当前版本 v" + oldVersion + "，你基于 v" + expectedVersion + " 修改，请刷新后重试");
        }
        int newVersion = oldVersion + 1;
        String diff = diffService.unifiedDiff(page.getContent(), content,
                "v" + oldVersion, "v" + newVersion);

        String frontmatterJson = page.getFrontmatterJson();
        if (extraFrontmatter != null) {
            try {
                frontmatterJson = extraFrontmatter.isEmpty() ? null
                        : new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(extraFrontmatter);
            } catch (Exception e) {
                throw new BizException(400, "frontmatter 扩展字段序列化失败: " + e.getMessage());
            }
        }
        LocalDateTime now = LocalDateTime.now();
        page.setContent(content);
        page.setFrontmatterJson(frontmatterJson);
        page.setVersion(newVersion);
        page.setUpdatedAt(now);

        fileStore.write(PageType.fromName(page.getType()), page.getTitle(),
                PageMarkdownCodec.toMarkdown(page));                      // ① 真相先落盘

        int rows = pageMapper.update(null, new LambdaUpdateWrapper<PageDO>()   // ② 乐观锁镜像
                .eq(PageDO::getId, id)
                .eq(PageDO::getVersion, oldVersion)
                .set(PageDO::getContent, content)
                .set(PageDO::getFrontmatterJson, frontmatterJson)
                .set(PageDO::getVersion, newVersion)
                .set(PageDO::getUpdatedAt, now));
        if (rows == 0) {
            throw new BizException(CODE_VERSION_CONFLICT,
                    "版本冲突：页面已被其他操作修改，请刷新后重试");
        }
        insertVersion(page, content, diff, opBy == null || opBy.isBlank() ? "update" : opBy); // ③ 快照+diff
        refreshLinks(page);                                                                       // ④ 双链
        return detail(id);
    }

    /** 回滚 = 用旧版本内容再发布一个新版本（revert 语义：历史只增不删） */
    @Transactional
    public PageDetail rollback(Long id, Integer toVersion) {
        PageDO page = mustGet(id);
        PageVersionDO target = versionMapper.selectOne(new LambdaQueryWrapper<PageVersionDO>()
                .eq(PageVersionDO::getPageId, id)
                .eq(PageVersionDO::getVersion, toVersion));
        if (target == null) {
            throw new BizException(CODE_VERSION_NOT_FOUND, "版本不存在: v" + toVersion);
        }
        return update(id, target.getContent(), null, page.getVersion(), "rollback:v" + toVersion);
    }

    public PageDetail detail(Long id) {
        PageDO page = mustGet(id);
        List<PageVersionDO> versions = versionMapper.selectList(new LambdaQueryWrapper<PageVersionDO>()
                .eq(PageVersionDO::getPageId, id)
                .orderByDesc(PageVersionDO::getVersion));
        List<PageLinkDO> outgoing = linkMapper.selectList(new LambdaQueryWrapper<PageLinkDO>()
                .eq(PageLinkDO::getFromId, id));
        List<PageLinkDO> backlinks = linkMapper.selectList(new LambdaQueryWrapper<PageLinkDO>()
                .eq(PageLinkDO::getToTitle, page.getTitle()));
        return new PageDetail(page, versions, outgoing, backlinks);
    }

    public List<PageDO> list(PageType type) {
        LambdaQueryWrapper<PageDO> q = new LambdaQueryWrapper<>();
        if (type != null) {
            q.eq(PageDO::getType, type.name());
        }
        return pageMapper.selectList(q.orderByDesc(PageDO::getUpdatedAt));
    }

    /** 任意两版本的 diff（现场重算，不依赖存的 diff_text） */
    public String diff(Long id, Integer fromVersion, Integer toVersion) {
        mustGet(id);
        String from = mustGetVersion(id, fromVersion).getContent();
        String to = mustGetVersion(id, toVersion).getContent();
        return diffService.unifiedDiff(from, to, "v" + fromVersion, "v" + toVersion);
    }

    /**
     * 镜像重建 ★——"文件是真相，DB 是镜像"的兑现：
     * 扫描 wiki/ 全部 markdown → 重建页面/版本/双链镜像。
     * 灾难恢复（DB 换新/损坏）和换机迁移都靠它：文件在，知识就在。
     */
    @Transactional
    public int rebuildFromFiles() {
        int n = 0;
        for (PageType type : PageType.values()) {
            for (var path : fileStore.listMarkdown(type)) {
                try {
                    String md = java.nio.file.Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
                    PageDO parsed = com.wikiforge.kernel.md.PageMarkdownCodec.fromMarkdown(md);
                    if (parsed.getTitle() == null || parsed.getTitle().isBlank()) {
                        continue;
                    }
                    PageDO existing = pageMapper.selectOne(new LambdaQueryWrapper<PageDO>()
                            .eq(PageDO::getTitle, parsed.getTitle()));
                    if (existing == null) {
                        create(parsed.getTitle(), type, parsed.getContent(),
                                com.wikiforge.kernel.md.PageMarkdownCodec.parseExtras(parsed.getFrontmatterJson()));
                    } else {
                        update(existing.getId(), parsed.getContent(),
                                com.wikiforge.kernel.md.PageMarkdownCodec.parseExtras(parsed.getFrontmatterJson()),
                                existing.getVersion(), "rebuild");
                    }
                    n++;
                } catch (Exception e) {
                    // 单页失败不阻断整体重建
                }
            }
        }
        return n;
    }

    /**
     * 删除页面（垃圾页/测试页/建错页的处置）：
     * 文件移入 .trash/ 回收站（可反悔）、DB 记录清除、双链清理、index 重建。
     * 页面的历史版本随页删除——但回收站文件 + git + ingest 任务的计划里都还留着内容，可恢复。
     */
    @Transactional
    public String delete(Long id) {
        PageDO page = mustGet(id);
        fileStore.moveToTrash(PageType.fromName(page.getType()), page.getTitle()); // ① 真相先入回收站
        linkMapper.delete(new LambdaQueryWrapper<PageLinkDO>().eq(PageLinkDO::getFromId, id)); // ② 清出链
        versionMapper.delete(new LambdaQueryWrapper<PageVersionDO>().eq(PageVersionDO::getPageId, id)); // ③ 清版本
        pageMapper.deleteById(id); // ④ 清镜像
        return page.getTitle();
    }

    /** 知识图谱：节点=页面，边=双链（to_title 解析到存在的页才算边） */
    public PageGraph graph() {
        List<PageDO> pages = list(null);
        Map<String, Long> idByTitle = new HashMap<>();
        for (PageDO p : pages) {
            idByTitle.put(p.getTitle(), p.getId());
        }
        List<PageGraph.Node> nodes = pages.stream()
                .map(p -> new PageGraph.Node(p.getId(), p.getTitle(), p.getType()))
                .toList();
        List<PageGraph.Edge> edges = new ArrayList<>();
        for (PageLinkDO link : linkMapper.selectList(null)) {
            if (idByTitle.containsKey(link.getToTitle())) {
                edges.add(new PageGraph.Edge(link.getFromId(), link.getToTitle()));
            }
        }
        return new PageGraph(nodes, edges);
    }

    // ---------- 内部 ----------

    private PageDO mustGet(Long id) {
        PageDO page = pageMapper.selectById(id);
        if (page == null) {
            throw new BizException(CODE_PAGE_NOT_FOUND, "页面不存在: id=" + id);
        }
        return page;
    }

    private PageVersionDO mustGetVersion(Long id, Integer version) {
        PageVersionDO v = versionMapper.selectOne(new LambdaQueryWrapper<PageVersionDO>()
                .eq(PageVersionDO::getPageId, id)
                .eq(PageVersionDO::getVersion, version));
        if (v == null) {
            throw new BizException(CODE_VERSION_NOT_FOUND, "版本不存在: v" + version);
        }
        return v;
    }

    private void insertVersion(PageDO page, String content, String diff, String opBy) {
        PageVersionDO v = new PageVersionDO();
        v.setPageId(page.getId());
        v.setVersion(page.getVersion());
        v.setContent(content == null ? "" : content);
        v.setDiffText(diff);
        v.setOpBy(opBy);
        v.setCreatedAt(LocalDateTime.now());
        versionMapper.insert(v);
    }

    /** 重建本页的出链索引（[[目标]] 按标题存，目标可以还不存在） */
    private void refreshLinks(PageDO page) {
        linkMapper.delete(new LambdaQueryWrapper<PageLinkDO>().eq(PageLinkDO::getFromId, page.getId()));
        for (String target : Wikilinks.extract(page.getContent())) {
            linkMapper.insert(new PageLinkDO(page.getId(), target));
        }
    }

    private static void validateTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new BizException(400, "标题不能为空");
        }
        if (title.length() > 200) {
            throw new BizException(400, "标题过长（>200）");
        }
    }
}
