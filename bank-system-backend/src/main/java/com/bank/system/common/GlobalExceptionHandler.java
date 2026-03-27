package com.bank.system.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器
 * 作用：拦截系统运行时的各种报错，封装成标准 JSON 返回给前端
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 拦截所有 RuntimeException
     */
    @ExceptionHandler(RuntimeException.class)
    public CommonResult<String> handleRuntimeException(RuntimeException e) {
        // 打印错误日志到控制台，方便排查
        log.error("系统业务异常: {}", e.getMessage());
        // 返回封装好的错误信息
        return CommonResult.failed(e.getMessage());
    }

    /**
     * 拦截其他未知的系统错误
     */
    @ExceptionHandler(Exception.class)
    public CommonResult<String> handleException(Exception e) {
        log.error("系统未知错误", e);
        return CommonResult.failed("系统繁忙，请稍后重试");
    }
}