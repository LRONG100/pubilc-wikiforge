-- WikiForge 体检 issue 表（MySQL 8，幂等）

CREATE TABLE IF NOT EXISTS lint_issue (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    type       VARCHAR(30)   NOT NULL COMMENT 'DEAD_LINK/ORPHAN/INDEX_MISSING/CONTRADICTION',
    detail     VARCHAR(1000) NOT NULL COMMENT '人类可读的问题描述',
    pages_json VARCHAR(2000) NULL COMMENT '涉及页面（JSON 数组）',
    status     VARCHAR(20)   NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CONFIRMED/IGNORED/FIXED',
    created_at DATETIME      NOT NULL,
    closed_at  DATETIME      NULL,
    PRIMARY KEY (id),
    KEY idx_lint_status (status),
    KEY idx_lint_type (type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'lint 体检问题闭环';
