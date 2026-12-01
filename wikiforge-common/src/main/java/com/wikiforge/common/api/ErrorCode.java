package com.wikiforge.common.api;

/**
 * 全局错误码约定：
 * - 0     成功
 * - 4xx   请求方问题（参数错/未登录/无权限/不存在）
 * - 5xx   服务方问题
 * - 10000+ 业务自定义（如 10001 工单不存在），后续按模块分段
 */
public enum ErrorCode {

    OK(0, "ok"),
    BAD_REQUEST(400, "请求参数不合法"),
    UNAUTHORIZED(401, "未登录"),
    FORBIDDEN(403, "无权限"),
    NOT_FOUND(404, "资源不存在"),
    INTERNAL_ERROR(500, "系统繁忙，请稍后重试");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
