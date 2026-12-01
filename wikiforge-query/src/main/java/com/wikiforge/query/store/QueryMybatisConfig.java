package com.wikiforge.query.store;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** 扫描本模块的 Mapper */
@Configuration
@MapperScan("com.wikiforge.query.store")
public class QueryMybatisConfig {
}
