package com.wikiforge.ingest.normalize;

/** 归一化器：一个格式一个实现，注册表按扩展名分发 */
public interface DocumentNormalizer {

    boolean supports(String fileName);

    NormalizedDoc normalize(String fileName, byte[] content);
}
