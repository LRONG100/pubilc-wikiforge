package com.wikiforge.common.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理：把异常翻译成统一的 Result，前端永远拿到同一种结构。
 *
 * 为什么它在 common 里：所有 Web 入口（一期 admin、二期拆分后的服务）共用一份。
 * 它能被扫到，靠的是应用入口 @SpringBootApplication(scanBasePackages = "com.wikiforge")。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 预期内的业务异常：warn 一条即可，不刷堆栈（刷了反而淹没有用日志） */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException e) {
        log.warn("业务异常: code={}, message={}", e.getCode(), e.getMessage());
        return Result.error(e.getCode(), e.getMessage());
    }

    /** 请求体解析失败（坏 JSON / 非 UTF-8 字节）：是调用方的错，报 400 而不是 500 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleBadBody(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return Result.error(ErrorCode.BAD_REQUEST);
    }

    /** 路径不存在：报 404 而不是 500（症状"接口没注册"一目了然） */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public Result<Void> handleNotFound(Exception e) {
        log.warn("路径不存在: {}", e.getMessage());
        return Result.error(ErrorCode.NOT_FOUND);
    }

    /** 未预期的异常：error 带完整堆栈（排查靠它），对外只给通用文案（不泄露内部细节） */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleUnknown(Exception e) {
        log.error("系统异常", e);
        return Result.error(ErrorCode.INTERNAL_ERROR);
    }
}
