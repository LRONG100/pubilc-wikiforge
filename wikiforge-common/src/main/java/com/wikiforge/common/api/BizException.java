package com.wikiforge.common.api;

/**
 * 业务异常：预期内的错误（如"工单不存在"）。
 * 抛它 → 全局异常处理器转成 Result 返回给前端；
 * 千万不要用它装"没预料到的 bug"——那是 RuntimeException，走 500 通道。
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
