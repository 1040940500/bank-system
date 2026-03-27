package com.bank.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.*;
import lombok.experimental.Accessors;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 核心账务系统-银行账户主档
 * 映射表名：t_account (存储客户资金头寸及账户状态)
 */
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@TableName("t_account")
public class Account implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 账户主键 ID */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属客户标识 */
    @TableField("customer_id")
    private Long customerId;

    /** 16位标准银行卡号 */
    @TableField("card_number")
    private String cardNumber;

    /**
     * 6位交易支付密码
     * 安全提示：数据库存储为 MD5 或散列后的摘要信息
     */
    @TableField("password")
    private String password;

    /** 账户可用余额 (实时头寸) */
    @TableField("balance")
    private BigDecimal balance;

    /**
     * 账户冻结金额
     * 业务场景：司法冻结、预授权占用等
     */
    @TableField("frozen_amount")
    private BigDecimal frozenAmount;

    /**
     * 账户运行状态
     * 1-NORMAL(正常), 2-LOSS(挂失), 3-FROZEN(冻结)
     */
    @TableField("status")
    private Integer status;

    /**
     * 账户分类
     * 1-一类户(全功能), 2-二类户(限额), 3-三类户(小额)
     */
    @TableField("account_type")
    private Integer accountType;
}