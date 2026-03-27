package com.bank.system.entity.dto;

import lombok.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 个人开户及 KYC 准入数据传输对象
 * 职能：承载实名认证、税务合规及反洗钱背景核查所需字段
 */
@Getter
@Setter
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class CustomerRegisterDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 客户法定姓名 (Real Name) */
    private String realName;

    /** 移动联系方式 - 用于下发签约验证码 */
    private String phone;

    /** 登录访问凭证 - 散列前明文 */
    private String password;

    /** 证件流水号 */
    private String idCardNo;

    /** 证件分类码 (如：1-二代身份证) */
    private Integer idCardType;

    /** 证件到期日 - 用于触发 KYC 更新预警 */
    private LocalDate idExpireDate;

    /**
     * 纳税人身份标识
     * 可选值参考：RESIDENT(居民), NON_RESIDENT(非居民)
     */
    private String taxStatus;

    /** 国籍代码 (ISO标准) */
    private String nationality;

    /** 现住址/通讯地址 */
    private String address;

    /** 职业分类 */
    private String occupation;

    /** 预计年收入规模 (用于反洗钱分级) */
    private BigDecimal annualIncome;
}