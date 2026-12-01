package com.wikiforge.admin.web;

import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 雪花 ID 的前端精度陷阱修复：
 * JS 的 Number 最大安全整数 2^53-1，Long 型 ID（如 2127348622406144002）在 JSON 里
 * 会被浏览器四舍五入成 ...44000——显示错、按 ID 操作会打到别的记录上。
 * 解法（业界标准）：ID 一律序列化成字符串，前端当字符串用。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer longIdsAsStrings() {
        return builder -> builder
                .serializerByType(Long.class, ToStringSerializer.instance)
                .serializerByType(Long.TYPE, ToStringSerializer.instance);
    }
}
