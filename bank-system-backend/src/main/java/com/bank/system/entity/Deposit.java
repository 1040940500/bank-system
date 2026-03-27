package com.bank.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 存款业务实体类
 * 对应数据库表：t_deposit
 *
 * @author DevTeam
 * @version 1.0
 */
@Data
@Accessors(chain = true)
@TableName("t_deposit")
public class Deposit implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 状态常量：正常 */
    public static final Integer STATUS_NORMAL = 0;
    /** 状态常量：已到期 */
    public static final Integer STATUS_FINISHED = 1;

    /**
     * 主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 客户ID
     */
    @TableField("customer_id")
    private Long customerId;

    /**
     * 存款金额
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 存款期限（月）
     */
    @TableField("term_months")
    private Integer termMonths;

    /**
     * 执行利率
     */
    @TableField("interest_rate")
    private BigDecimal interestRate;

    /**
     * 预期利息收益
     */
    @TableField("expected_interest")
    private BigDecimal expectedInterest;

    /**
     * 起息日期
     */
    @TableField("start_date")
    private LocalDate startDate;

    /**
     * 到期日期
     */
    @TableField("end_date")
    private LocalDate endDate;

    /**
     * 存单状态 (0:存续中 1:已结清 2:异常)
     */
    @TableField("status")
    private Integer status;

    /**
     * 业务创建时间
     * FieldFill.INSERT 表示插入时自动填充（需配置MyBatisPlus处理器，如无配置可忽略该属性）
     */
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}