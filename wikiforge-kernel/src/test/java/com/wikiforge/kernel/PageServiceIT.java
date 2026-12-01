package com.wikiforge.kernel;

import com.wikiforge.common.api.BizException;
import com.wikiforge.kernel.model.PageType;
import com.wikiforge.kernel.service.PageDetail;
import com.wikiforge.kernel.service.PageService;
import com.wikiforge.kernel.store.PageFileStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 知识内核集成测试：跑在**真 MySQL**（Testcontainers 拉起）上。
 * 无 Docker 的机器自动跳过（disabledWithoutDocker）——CI/本地都友好。
 * 覆盖：建页/改页/乐观锁冲突/diff/回滚/双链/重名——stage-3 的验收物证。
 */
@SpringBootTest(classes = KernelTestApplication.class, properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/schema-kernel.sql",
        "wiki.root=target/it-wiki"
})
@Testcontainers(disabledWithoutDocker = true)
class PageServiceIT {

    @Container
    @ServiceConnection
    static MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    @Autowired
    PageService pageService;

    @Autowired
    PageFileStore fileStore;

    @Test
    @DisplayName("建页：DB 镜像 + 文件真相 + v1 快照 + 双链 四件齐")
    void create_page_four_artifacts() {
        PageDetail d = pageService.create("IT-设备A", PageType.ENTITY,
                "正文见 [[IT-故障模式T]]", Map.of("tags", java.util.List.of("设备")));

        assertThat(d.page().getVersion()).isEqualTo(1);
        assertThat(d.versions()).hasSize(1);
        assertThat(d.outgoing()).extracting("toTitle").containsExactly("IT-故障模式T");
        // 文件真相存在且含 frontmatter
        String md = fileStore.read(PageType.ENTITY, "IT-设备A");
        assertThat(md).startsWith("---").contains("title: IT-设备A").contains("正文见 [[IT-故障模式T]]");
    }

    @Test
    @DisplayName("改页：version+1、diff 快照带 -/+、乐观锁生效")
    void update_with_diff_and_optimistic_lock() {
        PageDetail created = pageService.create("IT-改页测试", PageType.CONCEPT, "第一版内容", null);

        PageDetail updated = pageService.update(created.page().getId(), "第二版内容", null, 1, "tester");

        assertThat(updated.page().getVersion()).isEqualTo(2);
        assertThat(updated.versions().get(0).getDiffText()).contains("-第一版内容").contains("+第二版内容");

        // 用过期版本号再改 → 冲突
        assertThatThrownBy(() -> pageService.update(created.page().getId(), "想无声覆盖", null, 1, "racer"))
                .isInstanceOfSatisfying(BizException.class, e ->
                        assertThat(e.getCode()).isEqualTo(PageService.CODE_VERSION_CONFLICT));
    }

    @Test
    @DisplayName("回滚：内容回到 v1，但历史只增不删（v3 是回滚产生的新版本）")
    void rollback_creates_new_version() {
        PageDetail created = pageService.create("IT-回滚测试", PageType.SYNTHESIS, "原始结论", null);
        pageService.update(created.page().getId(), "被改坏的结论", null, 1, "tester");

        PageDetail rolled = pageService.rollback(created.page().getId(), 1);

        assertThat(rolled.page().getContent()).isEqualTo("原始结论");
        assertThat(rolled.page().getVersion()).isEqualTo(3);
        assertThat(rolled.versions()).hasSize(3);
        assertThat(rolled.versions().get(0).getOpBy()).isEqualTo("rollback:v1");
    }

    @Test
    @DisplayName("双链反查：A 写 [[B]]，B 的 backlinks 能看到 A")
    void backlinks_resolved_by_title() {
        pageService.create("IT-链源A", PageType.ENTITY, "关联 [[IT-链目标B]]", null);
        PageDetail b = pageService.create("IT-链目标B", PageType.ENTITY, "我是目标", null);

        assertThat(b.backlinks()).extracting("fromId").isNotEmpty();
    }

    @Test
    @DisplayName("重名拒绝 + 不存在的页/版本有明确错误码")
    void error_codes() {
        pageService.create("IT-重名页", PageType.ENTITY, "x", null);
        assertThatThrownBy(() -> pageService.create("IT-重名页", PageType.ENTITY, "y", null))
                .isInstanceOfSatisfying(BizException.class, e ->
                        assertThat(e.getCode()).isEqualTo(PageService.CODE_TITLE_EXISTS));
        assertThatThrownBy(() -> pageService.detail(999999L))
                .isInstanceOfSatisfying(BizException.class, e ->
                        assertThat(e.getCode()).isEqualTo(PageService.CODE_PAGE_NOT_FOUND));
    }
}
