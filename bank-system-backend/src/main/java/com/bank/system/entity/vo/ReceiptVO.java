package com.bank.system.entity.vo;

import lombok.*;
import lombok.experimental.Accessors;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 银行电子交易回单视图载体
 * 职能：承载票据要素、大写金额转换结果及防伪完整性校验码
 */
@Getter
@Setter
@ToString
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
public class ReceiptVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 电子回单唯一流水标识 (Unique Voucher Serial) */
    private String receiptNo;

    /** 付款方结算户全称 */
    private String fromRealName;

    /** 付款方核心账号/卡号 */
    private String fromCardNo;

    /** 收款方结算户全称 */
    private String toRealName;

    /** 收款方核心账号/卡号 */
    private String toCardNo;

    /** 交易原始发生额 */
    private BigDecimal amount;

    /**
     * 财务合规大写金额
     * 提示：按银行规范转换，如“壹拾元整”
     */
    private String amountWords;

    /** 业务分类描述：如行内转账、跨行汇款、季度计息 */
    private String transactionType;

    /** 账务处理完成时间 */
    private LocalDateTime transTime;

    /**
     * 电子防伪摘要签章
     * 算法：由流水号与系统内盐值执行 Hashing 运算，用于凭证真实性溯源
     */
    private String digitalSeal;

    /** 交易回执状态：SUCCESS/FAILED/PROCESSING */
    private String status;
}