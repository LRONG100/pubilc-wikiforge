-- WikiForge 知识内核表结构（MySQL 8）
-- 幂等：重复执行无副作用（spring.sql.init.mode=always 每次启动都会跑）

CREATE TABLE IF NOT EXISTS wiki_page (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    title            VARCHAR(200) NOT NULL COMMENT '页面标题（全局唯一，双链按标题引用）',
    type             VARCHAR(20)  NOT NULL COMMENT 'SOURCE/ENTITY/CONCEPT/SYNTHESIS',
    content          MEDIUMTEXT   NOT NULL COMMENT 'markdown 正文（不含 frontmatter）',
    frontmatter_json TEXT         NULL COMMENT 'frontmatter 扩展字段（tags/sources 等）',
    version          INT          NOT NULL DEFAULT 1,
    created_at       DATETIME     NOT NULL,
    updated_at       DATETIME     NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_page_title (title)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '知识页（markdown 真相源的 DB 镜像）';

CREATE TABLE IF NOT EXISTS page_version (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    page_id    BIGINT      NOT NULL,
    version    INT         NOT NULL,
    content    MEDIUMTEXT  NOT NULL COMMENT '该版本内容快照',
    diff_text  MEDIUMTEXT  NULL COMMENT '相对上一版的 unified diff',
    op_by      VARCHAR(50) NULL COMMENT '操作来源：create/update/rollback:vN/ingest:...',
    created_at DATETIME    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_page_ver (page_id, version)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '版本历史（只增不删，回滚=revert 出新版本）';

CREATE TABLE IF NOT EXISTS page_link (
    id        BIGINT       NOT NULL AUTO_INCREMENT,
    from_id   BIGINT       NOT NULL COMMENT '链接来源页 id',
    to_title  VARCHAR(200) NOT NULL COMMENT '链接目标标题（目标可尚不存在——lint 据此查死链/缺页）',
    PRIMARY KEY (id),
    KEY idx_link_from (from_id),
    KEY idx_link_to (to_title)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '[[wikilink]] 反向索引';
