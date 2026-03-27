package com.bank.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.*;
import lombok.experimental.Accessors;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 核心账户系统 - 客户个人主档 (CIF)
 * 映射表名：t_customer
 * 业务职能：承载客户实名信息、KYC合规等级、风险承受能力及审计轨迹
 */
@Getter
@Setter
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@TableName("t_customer")
public class Customer implements Serializable {

    private static final long serialVersionUID = 748291038475L;

    /** 物理主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /* ===========================================================
     * 基础身份要素 (Basic Identity)
     * =========================================================== */

    /** 银行内部唯一索引号 (Unique CIF Number) */
    @TableField("customer_no")
    private String customerNo;

    /** 客户法定姓名 - 需与证件保持一致 */
    @TableField("real_name")
    private String realName;

    /** 预留手机号 - 核心业务通知及登录主键 */
    @TableField("phone")
    private String phone;

    /** 登录访问凭证 - 数据库存储摘要哈希值 */
    @TableField("password")
    private String password;

    /* ===========================================================
     * 合规与反洗钱要素 (KYC & AML)
     * =========================================================== */

    /** 证件种类代码 (1:二代身份证, 2:护照, 3:营业执照等) */
    @TableField("id_card_type")
    private Integer idCardType;

    /** 证件号码 - 存储建议加密或脱敏 */
    @TableField("id_card_no")
    private String idCardNo;

    /** 证件有效期截止日 - 用于触发身份重新核验流程 */
    @TableField("id_expire_date")
    private LocalDate idExpireDate;

    /** 客户国籍代码 (ISO 3166标准) */
    @TableField("nationality")
    private String nationality;

    /** 纳税身份属性 (如: 中国税收居民/非居民) */
    @TableField("tax_status")
    private String taxStatus;

    /* ===========================================================
     * 客户画像与社会属性
     * =========================================================== */

    /** 性别代码 (0:未说明, 1:男, 2:女) */
    @TableField("gender")
    private Integer gender;

    /** 出生日期 - 用于合规年龄限制校验 */
    @TableField("birthday")
    private LocalDate birthday;

    /** 核心联系邮箱 */
    @TableField("email")
    private String email;

    /** 通讯地址 - 对应客户常住地 */
    @TableField("address")
    private String address;

    /** 职业分类代码 */
    @TableField("occupation")
    private String occupation;

    /** 客户申报价年收入 (用于洗钱风险分级) */
    @TableField("annual_income")
    private BigDecimal annualIncome;

    /* ===========================================================
     * 运营与风险控制参数
     * =========================================================== */

    /** 系统角色权限等级 */
    @TableField("role")
    private Integer role;

    /** 投资风险承受能力评级 (R1-R5) */
    @TableField("risk_level")
    private Integer riskLevel;

    /** 客户忠诚度积分余额 */
    @TableField("points")
    private Integer points;

    /* ===========================================================
     * 系统审计与状态控制
     * =========================================================== */

    /** 记录创建时间 */
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 记录最后一次更新时间 */
    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除标识 (0:活动, 1:已归档/注销) */
    @TableLogic
    @TableField("is_deleted")
    private Integer isDeleted;
}