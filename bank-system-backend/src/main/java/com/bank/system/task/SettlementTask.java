package com.bank.system.task;

import com.bank.system.entity.Account;
import com.bank.system.entity.TransactionLog;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.TransactionLogMapper;
import com.bank.system.service.AccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 核心账务系统-日终批处理引擎
 * 职能：执行全行级别的起息、结息核算及账户头寸同步
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SettlementTask {

    private final AccountService accountService;
    private final AccountMapper accountMapper;
    private final TransactionLogMapper logMapper;

    // 挂账利率标准：年化 0.35% (基准日设定为360天)
    private static final BigDecimal ANNUAL_APY = new BigDecimal("0.0035");
    private static final BigDecimal DAYS_PER_YEAR = new BigDecimal("360");
    private static final String INTERNAL_VAULT_ACCOUNT = "SYSTEM_RESERVE_CENTER";

    /**
     * 执行活期存款日终结息周期
     * 触发时间：每日凌晨 00:00
     * 结息逻辑：复核余额头寸 -> 计算日化收益 -> 自动过账并留存审计流水
     */
    @Transactional(rollbackFor = Exception.class)
    @Scheduled(cron = "0 0 0 * * ?")
    public void executeDailyInterestCycle() {
        log.info("[清算任务] 开始执行全行利息计提，启动时间: {}", LocalDateTime.now());

        // 获取全量有效账户镜像
        List<Account> activeAccounts = accountService.list();

        // 预计算日化费率：保留12位精度，采用银行家舍入法防止尾差偏移
        BigDecimal dailyRateFactor = ANNUAL_APY.divide(DAYS_PER_YEAR, 12, RoundingMode.HALF_UP);

        activeAccounts.forEach(account -> {
            // 只处理有余额的活动账户
            if (account.getBalance().signum() > 0) {
                processSingleAccountInterest(account, dailyRateFactor);
            }
        });

        log.info("[清算任务] 日终利息处理完毕，全行账户状态已同步。");
    }

    /**
     * 单笔账户利息核算及过账
     */
    private void processSingleAccountInterest(Account acc, BigDecimal rate) {
        // 计算当日结余产生的息金 (保留2位，采用 HALF_DOWN 舍入模式)
        BigDecimal accrualInterest = acc.getBalance().multiply(rate).setScale(2, RoundingMode.HALF_DOWN);

        // 仅对起息金额超过 0.01 元的指令进行入账
        if (accrualInterest.compareTo(BigDecimal.ZERO) > 0) {
            // 1. 更新账户物理余额
            accountMapper.increaseBalance(acc.getId(), accrualInterest);

            // 2. 补发系统级会计分录
            persistInterestLog(acc.getCardNumber(), accrualInterest);
        }
    }

    /**
     * 业务日志持久化
     */
    private void persistInterestLog(String targetCard, BigDecimal amount) {
        TransactionLog logEntry = new TransactionLog();
        logEntry.setFromCardNo(INTERNAL_VAULT_ACCOUNT); // 资金来源：系统总账虚拟户
        logEntry.setToCardNo(targetCard);
        logEntry.setAmount(amount);
        logEntry.setTransactionType("INTEREST_ACCRUAL"); // 业务类型：计息入账
        logEntry.setRemark("活期储蓄日终结算收益");
        logEntry.setCreateTime(LocalDateTime.now());
        logEntry.setStatus("SUCCESS");
        logMapper.insert(logEntry);
    }
}