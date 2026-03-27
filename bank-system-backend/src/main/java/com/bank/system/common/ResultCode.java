package com.bank.system.common;

/**
 * 业务响应状态码枚举
 */
public enum ResultCode {

    SUCCESS(200, "业务受理成功"),
    FAILED(500, "系统内部异常，请联系管理员"),
    VALIDATE_FAILED(404, "参数检验不通过"),
    unauthorized(401, "暂未登录或Token已过期"),
    FORBIDDEN(403, "无权限执行此操作"),

    // 银行业务特定错误码
    BALANCE_NOT_ENOUGH(6001, "账户余额不足"),
    ACCOUNT_FROZEN(6002, "账户已被冻结，无法交易"),
    PASSWORD_ERROR(6003, "支付密码错误");

    private long code;
    private String message;

    private ResultCode(long code, String message) {
        this.code = code;
        this.message = message;
    }

    public long getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}