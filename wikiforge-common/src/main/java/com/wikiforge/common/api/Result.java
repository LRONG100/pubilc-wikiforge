package com.wikiforge.common.api;

/**
 * 统一响应体：所有 REST 接口都用它包一层。
 * code = 0 表示成功；非 0 见 {@link ErrorCode} 或业务自定义码（10000 起步）。
 *
 * 用 record 是因为它就是"值对象"：不可变、自动 equals/hashCode/toString、免写样板代码。
 */
public record Result<T>(int code, String message, T data) {

    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.OK.getCode(), ErrorCode.OK.getMessage(), data);
    }

    public static Result<Void> ok() {
        return ok(null);
    }

    public static <T> Result<T> error(ErrorCode errorCode) {
        return new Result<>(errorCode.getCode(), errorCode.getMessage(), null);
    }

    public static <T> Result<T> error(int code, String message) {
        return new Result<>(code, message, null);
    }

    /** 便捷判断：前端/测试不用记"成功码是 0"这个约定 */
    public boolean isSuccess() {
        return code == ErrorCode.OK.getCode();
    }
}
