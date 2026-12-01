-- WikiForge 问答用量日志（成本看板数据源）

CREATE TABLE IF NOT EXISTS query_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    question    VARCHAR(500) NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    cited_count INT          NOT NULL DEFAULT 0,
    tokens      BIGINT       NOT NULL DEFAULT 0,
    created_at  DATETIME     NOT NULL,
    PRIMARY KEY (id),
    KEY idx_query_time (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '问答用量（成本记账）';
