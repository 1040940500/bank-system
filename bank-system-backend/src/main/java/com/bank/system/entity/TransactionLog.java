package com.bank.system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.*;
import lombok.experimental.Accessors;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 核心账务系统 - 交易流水凭证
 * 映射表名：t_transaction_log
 * 业务职能：记录全行资金调拨、互联清算及内部账务轧差详情
 */
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@TableName("t_transaction_log")
public class TransactionLog implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 凭证唯一标识 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /* ===========================================================
     * 账户要素 (Accounting Elements)
     * =========================================================== */

    /** 付款方核心账号 */
    @TableField("from_card_no")
    private String fromCardNo;

    /** 收款方核心账号 */
    @TableField("to_card_no")
    private String toCardNo;

    /* ===========================================================
     * 交易详情 (Transaction Details)
     * =========================================================== */

    /** 交易发生金额 */
    @TableField("amount")
    private BigDecimal amount;

    /** 业务分类：TRANSFER-转账, INTEREST-结息, LOAN-信贷发放等 */
    @TableField("transaction_type")
    private String transactionType;

    /** 账务摘要说明 */
    @TableField("remark")
    private String remark;

    /* ===========================================================
     * 状态控制与路由 (Control & Routing)
     * =========================================================== */

    /**
     * 账务处理状态
     * 可选值：SUCCESS(成功), PROCESSING(处理中/待清算), FAILED(失败/已冲正)
     */
    @TableField("status")
    private String status;

    /**
     * 清算路由标识
     * 0: 行内划转 (Intra-bank), 1: 跨行清算 (Inter-bank)
     */
    @TableField("is_cross_bank")
    private Integer isCrossBank;

    /** 记账时间（系统自动填充） */
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}