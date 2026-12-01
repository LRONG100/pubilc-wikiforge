package com.wikiforge.engine.llm;

/**
 * LLM 调用失败：网络问题、鉴权失败、协议错误统一从这出去。
 * message 面向"人"可读（排查时第一眼看的），原始响应体附在细节里。
 *
 * 为什么不复用 BizException：LLM 挂了是系统问题不是业务问题，
 * 两者在告警/重试策略上待遇不同（stage-5 的容错会区分）。
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
