package com.bank.system.service;

import com.bank.system.entity.vo.ReceiptVO;
import com.baomidou.mybatisplus.extension.service.IService;
import com.bank.system.entity.Account;
import java.math.BigDecimal;

/**
 * 账户业务接口
 */
public interface AccountService extends IService<Account> {

    /**
     * 根据用户ID获取账户信息
     */
    Account getAccountByUserId(Long userId);

    /**
     * 获取电子回单详情 (亮点功能)
     * @param logId 交易流水ID
     */
    ReceiptVO getTransactionReceipt(Long logId);

    /**
     * 行内转账业务
     * @param userId      当前登录用户ID
     * @param toCardNo    收款方卡号
     * @param amount      转账金额
     * @param payPassword 支付密码
     * @return 交易成功后的流水ID (方便前端直接查看回单)
     */
    Long transfer(Long userId, String toCardNo, BigDecimal amount, String payPassword, Integer isCrossBank);
}