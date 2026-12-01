package com.wikiforge.lint.store;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** 扫描本模块的 Mapper */
@Configuration
@MapperScan("com.wikiforge.lint.store")
public class LintMybatisConfig {
}
