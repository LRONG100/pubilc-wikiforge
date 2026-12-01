-- WikiForge 编译流水线任务表（MySQL 8，幂等）

CREATE TABLE IF NOT EXISTS ingest_task (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    source_name  VARCHAR(300) NOT NULL COMMENT '源资料名',
    sha256       CHAR(64)     NOT NULL COMMENT '内容指纹（增量缓存键：同内容零成本）',
    status       VARCHAR(20)  NOT NULL COMMENT 'SUBMITTED/COMPILING/PLANNED/CONFIRMED/REJECTED/FAILED/DLQ',
    plan_json    MEDIUMTEXT   NULL COMMENT '暂存计划：analysis + 各页内容与 diff（确认前不动 wiki；编译中作为 checkpoint）',
    source_markdown MEDIUMTEXT NULL COMMENT '归一化后的原文（断点续跑时不必重新归一化）',
    retry_count  INT          NOT NULL DEFAULT 0 COMMENT '已重试次数（at-least-once 消费）',
    last_error   VARCHAR(500) NULL COMMENT '最近一次失败原因',
    total_tokens BIGINT       NOT NULL DEFAULT 0 COMMENT '编译消耗（成本记账）',
    created_at   DATETIME     NOT NULL,
    updated_at   DATETIME     NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ingest_sha (sha256)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '编译任务：先暂存计划、人确认后才落库';
