package com.bank.system.entity.dto;

import lombok.*;
import java.io.Serializable;

/**
 * 终端身份准入请求对象
 * 职能：封装移动端/网页端登录凭证及人机校验票据
 */
@Getter
@Setter
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class LoginDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 绑定手机号
     * 业务指引：作为系统主登录标识（Principal）
     */
    private String phone;

    /**
     * 登录访问凭证
     * 提示：前端传输前建议进行初步脱敏或 Base64 处理
     */
    private String password;

    /**
     * 终端回填的验证码字符
     */
    private String captchaCode;

    /**
     * 验证码关联序列号
     * 说明：用于在 Redis 缓存中检索对应的真值进行匹配
     */
    private String captchaUuid;
}