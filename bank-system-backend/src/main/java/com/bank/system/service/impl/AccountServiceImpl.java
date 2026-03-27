package com.bank.system.service.impl;

import cn.hutool.core.convert.Convert;
import cn.hutool.crypto.SecureUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.bank.system.entity.Account;
import com.bank.system.entity.Customer;
import com.bank.system.entity.TransactionLog;
import com.bank.system.entity.vo.ReceiptVO;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.CustomerMapper;
import com.bank.system.mapper.TransactionLogMapper;
import com.bank.system.service.AccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 核心账户业务实现层
 * 职能：处理资金结算、账务对冲及电子凭证解析
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl extends ServiceImpl<AccountMapper, Account> implements AccountService {

    private final AccountMapper accountMapper;
    private final TransactionLogMapper logMapper;
    private final CustomerMapper customerMapper;

    @Override
    public Account getAccountByUserId(Long userId) {
        return this.getOne(Wrappers.lambdaQuery(Account.class)
                .eq(Account::getCustomerId, userId)
                .last("LIMIT 1"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long transfer(Long userId, String toCardNo, BigDecimal amount, String payPassword, Integer isCrossBank) {
        Assert.isTrue(amount != null && amount.signum() > 0, "转账额度不合法");

        Account payerAcc = Optional.ofNullable(getAccountByUserId(userId))
                .orElseThrow(() -> new RuntimeException("付款账户凭证失效"));

        if (!payerAcc.getPassword().equals(SecureUtil.md5(payPassword))) {
            throw new RuntimeException("支付安全授权失败：密码错误");
        }

        if (accountMapper.decreaseBalance(payerAcc.getId(), amount) <= 0) {
            throw new RuntimeException("账户可用头寸不足");
        }

        Account payeeAcc = this.getOne(Wrappers.lambdaQuery(Account.class).eq(Account::getCardNumber, toCardNo));

        TransactionLog txLog = new TransactionLog();
        String currentStatus = "SUCCESS";
        String remarkMsg = "";

        if (Integer.valueOf(1).equals(isCrossBank)) {
            if (payeeAcc != null) {
                throw new RuntimeException("智能路由拦截：该卡号隶属本行，请切换至【内行实时】模式");
            }
            currentStatus = "PROCESSING";
            remarkMsg = "指令已挂起：等待中央银行支付系统回执";
        } else {
            if (payeeAcc == null) {
                throw new RuntimeException("智能路由拦截：未在本行查见此卡号，请核对或切换至【跨行】模式");
            }
            if (payerAcc.getCardNumber().equals(toCardNo)) {
                throw new RuntimeException("业务拒绝：收款账户不能与付款账户相同");
            }
            accountMapper.increaseBalance(payeeAcc.getId(), amount);
            remarkMsg = "内行转账：资金即时过账";
        }


        int earnedPoints = amount.divide(new BigDecimal("100"), 0, java.math.RoundingMode.DOWN).intValue();
        if (earnedPoints > 0) {
            Customer customer = customerMapper.selectById(userId);
            if (customer != null) {

                int currentPoints = customer.getPoints() == null ? 0 : customer.getPoints();
                customer.setPoints(currentPoints + earnedPoints);
                customerMapper.updateById(customer);


                remarkMsg += " (获赠积分: " + earnedPoints + ")";
            }
        }

        txLog.setRemark(remarkMsg);


        return archiveTransaction(payerAcc.getCardNumber(), toCardNo, amount, isCrossBank, currentStatus, txLog);
    }

    private void processIntraBankCredit(String cardNo, BigDecimal amt) {
        Account payeeAcc = this.getOne(Wrappers.lambdaQuery(Account.class).eq(Account::getCardNumber, cardNo));
        if (payeeAcc == null) throw new RuntimeException("接收方账户不存在或卡号非法");
        accountMapper.increaseBalance(payeeAcc.getId(), amt);
    }

    private Long archiveTransaction(String from, String to, BigDecimal amt, Integer cross, String st, TransactionLog log) {
        log.setFromCardNo(from);
        log.setToCardNo(to);
        log.setAmount(amt);
        log.setTransactionType("TRANSFER");
        log.setCreateTime(LocalDateTime.now());
        log.setIsCrossBank(cross);
        log.setStatus(st);
        logMapper.insert(log);
        return log.getId();
    }

    @Override
    public ReceiptVO getTransactionReceipt(Long logId) {
        TransactionLog tx = Optional.ofNullable(logMapper.selectById(logId))
                .orElseThrow(() -> new RuntimeException("未检索到目标流水记录"));

        ReceiptVO receipt = new ReceiptVO();

        // 1. 设置状态，供前端显示成功/失败印章
        receipt.setStatus(tx.getStatus());

        String suffix = tx.getCreateTime() != null ?
                String.format("%03d", tx.getCreateTime().getNano() / 1000000) : "000";
        receipt.setReceiptNo("E-REC-" + suffix + tx.getId());

        receipt.setAmount(tx.getAmount());
        receipt.setAmountWords(Convert.digitToChinese(tx.getAmount()));
        receipt.setTransTime(tx.getCreateTime());

        String sealPlain = String.format("%d|%s|BANK_INTERNAL_V5", tx.getId(), tx.getAmount());
        receipt.setDigitalSeal(SecureUtil.md5(sealPlain).toUpperCase());

        dispatchReceiptParties(receipt, tx);

        return receipt;
    }

    private void dispatchReceiptParties(ReceiptVO vo, TransactionLog log) {
        String bizType = log.getTransactionType();

        switch (Optional.ofNullable(bizType).orElse("UNKNOWN")) {
            case "TRANSFER":
                vo.setTransactionType("个人汇款业务");
                attachMemberInfo(vo, log.getFromCardNo(), true);
                attachMemberInfo(vo, log.getToCardNo(), false);
                break;
            case "INTEREST":
                vo.setTransactionType("活期储蓄计息");
                vo.setFromRealName("中央结算节点");
                vo.setFromCardNo("SYS_INTERNAL_RES");
                attachMemberInfo(vo, log.getToCardNo(), false);
                break;
            case "LOAN_IN":
                vo.setTransactionType("授信资金发放");
                vo.setFromRealName("信贷审批池");
                vo.setFromCardNo("CREDIT_POOL_88");
                attachMemberInfo(vo, log.getToCardNo(), false);
                break;

            case "REPAYMENT":
                vo.setTransactionType("信用卡还款业务");
                attachMemberInfo(vo, log.getFromCardNo(), true); // 付款方：客户储蓄卡
                vo.setToRealName("信用卡中心");
                vo.setToCardNo("CREDIT_BILL_SETTLE");
                break;

            case "CC_SPEND":
                vo.setTransactionType("信用卡在线支付");
                vo.setFromRealName("信用卡持卡人");
                vo.setFromCardNo(log.getFromCardNo());
                vo.setToRealName("银联商户中心");
                vo.setToCardNo("MERCHANT_POS_888");
                break;
            default:
                vo.setTransactionType("银行综合业务");
                vo.setFromCardNo(log.getFromCardNo());
                vo.setToCardNo(log.getToCardNo());
        }
    }

    private void attachMemberInfo(ReceiptVO vo, String cardNo, boolean isPayer) {
        Account acc = accountMapper.selectOne(Wrappers.lambdaQuery(Account.class).eq(Account::getCardNumber, cardNo));
        String name = Optional.ofNullable(acc)
                .map(a -> customerMapper.selectById(a.getCustomerId()))
                .map(Customer::getRealName)
                .orElse("外部账户");

        if (isPayer) {
            vo.setFromCardNo(cardNo);
            vo.setFromRealName(name);
        } else {
            vo.setToCardNo(cardNo);
            vo.setToRealName(name);
        }
    }
}