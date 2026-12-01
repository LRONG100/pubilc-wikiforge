package com.wikiforge.kernel.store;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** 扫描 MyBatis-Plus 的 Mapper 接口（admin 启动类扫 com.wikiforge 时带出本配置） */
@Configuration
@MapperScan("com.wikiforge.kernel.store")
public class KernelMybatisConfig {
}
