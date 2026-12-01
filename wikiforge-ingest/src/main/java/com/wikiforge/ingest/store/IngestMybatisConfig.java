package com.wikiforge.ingest.store;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** 扫描本模块的 Mapper（kernel 的 MapperScan 不跨模块，各管各的） */
@Configuration
@MapperScan("com.wikiforge.ingest.store")
public class IngestMybatisConfig {
}
