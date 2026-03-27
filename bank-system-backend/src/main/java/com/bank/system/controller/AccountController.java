package com.bank.system.controller;

import com.bank.system.common.CommonResult;
import com.bank.system.entity.Account;
import com.bank.system.entity.Customer;
import com.bank.system.entity.Deposit;
import com.bank.system.entity.TransactionLog;
import com.bank.system.entity.vo.ReceiptVO;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.CustomerMapper;
import com.bank.system.mapper.DepositMapper;
import com.bank.system.mapper.TransactionLogMapper;
import com.bank.system.service.AccountService;
import com.bank.system.service.CustomerService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 银行核心账务与增值业务调度中心
 * 承载功能：资产透视、资金调拨、信贷评估、合约储蓄及客户忠诚度管理
 */
@Slf4j
@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final CustomerService customerService;
    private final AccountMapper accountMapper;
    private final CustomerMapper customerMapper;
    private final DepositMapper depositMapper;
    private final TransactionLogMapper transactionLogMapper;
    private final JdbcTemplate db;

    /**
     * 资产全景视图：集成实时头寸、存量负债、七日动态演变及风险画像
     */
    /**
     * 资产全景视图：集成实时头寸、存量负债、七日动态演变及风险画像
     */
    @GetMapping("/info")
    public CommonResult<Map<String, Object>> queryAssetOverview(HttpServletRequest request) {
        final Long uid = (Long) request.getAttribute("currentUserId");
        Account profile = accountService.getAccountByUserId(uid);
        Customer member = customerService.getById(uid);

        if (Objects.isNull(profile)) {
            return CommonResult.failed("账户凭证失效或主体未绑定");
        }

        String card = profile.getCardNumber();

        // A. 统计总借入本金
        String loanSql = "SELECT IFNULL(SUM(amount), 0) FROM t_transaction_log WHERE to_card_no = ? AND transaction_type = 'LOAN_IN'";
        BigDecimal totalBorrowed = Optional.ofNullable(db.queryForObject(loanSql, BigDecimal.class, card))
                .orElse(BigDecimal.ZERO);

        // B. 统计总产生利息
        String interestSql = "SELECT IFNULL(SUM(amount), 0) FROM t_transaction_log WHERE to_card_no = ? AND transaction_type = 'LOAN_INTEREST'";
        BigDecimal totalInterest = Optional.ofNullable(db.queryForObject(interestSql, BigDecimal.class, card))
                .orElse(BigDecimal.ZERO);

        // C. 统计总还款金额
        String repaySql = "SELECT IFNULL(SUM(amount), 0) FROM t_transaction_log WHERE from_card_no = ? AND transaction_type = 'LOAN_REPAY'";
        BigDecimal totalRepayed = Optional.ofNullable(db.queryForObject(repaySql, BigDecimal.class, card))
                .orElse(BigDecimal.ZERO);

        // D. 计算净负债
        BigDecimal liability = totalBorrowed.add(totalInterest).subtract(totalRepayed);

        // E.防止数据异常导致负数负债
        if (liability.compareTo(BigDecimal.ZERO) < 0) {
            liability = BigDecimal.ZERO;
        }

        List<String> trendX = new ArrayList<>();
        List<BigDecimal> trendY = new ArrayList<>();
        LocalDate cursor = LocalDate.now();
        BigDecimal balanceRunner = profile.getBalance();

        String changeSql = "SELECT DATE(create_time) as d, " +
                "SUM(CASE WHEN to_card_no = ? THEN amount ELSE -amount END) as diff " +
                "FROM t_transaction_log " +
                "WHERE (from_card_no = ? OR to_card_no = ?) " +
                "AND create_time >= DATE_SUB(CURDATE(), INTERVAL 7 DAY) " +
                "GROUP BY d ORDER BY d DESC";

        List<Map<String, Object>> dailyDiffs = db.queryForList(changeSql, card, card, card);
        Map<String, BigDecimal> diffMap = new HashMap<>();
        dailyDiffs.forEach(row -> diffMap.put(row.get("d").toString(),
                new BigDecimal(row.get("diff").toString())));

        for (int i = 0; i < 7; i++) {
            LocalDate d = cursor.minusDays(i);
            trendX.add(0, d.getMonthValue() + "-" + d.getDayOfMonth());
            trendY.add(0, balanceRunner);
            // 逆向轧差：前日余额 = 今日余额 - 今日变动量
            balanceRunner = balanceRunner.subtract(diffMap.getOrDefault(d.toString(), BigDecimal.ZERO));
        }

        // 3. 组装视图数据，Key保持与前端完全一致
        Map<String, Object> view = new HashMap<>();
        view.put("account", profile);
        view.put("totalDebt", liability);
        view.put("trendX", trendX);
        view.put("trendY", trendY);
        view.put("points", Optional.ofNullable(member.getPoints()).orElse(0));
        view.put("riskLevel", member.getRiskLevel());

        return CommonResult.success(view);
    }
    /**
     * 2. 申请贷款 (修复负数漏洞 + 增加利息)
     */
    @PostMapping("/loan/apply")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> applyLoan(HttpServletRequest request, @RequestBody Map<String, Object> params) {
        Long userId = (Long) request.getAttribute("currentUserId");
        BigDecimal principal = new BigDecimal(params.get("amount").toString());

        if (principal.compareTo(BigDecimal.ZERO) <= 0) {
            return CommonResult.failed("非法操作：贷款金额必须大于0");
        }

        // AI 风控校验
        int creditScore = customerService.calculateAiCreditScore(userId);
        if (creditScore < 600) return CommonResult.failed("AI评分不足(" + creditScore + ")，无法授信");

        Account account = accountService.getAccountByUserId(userId);

        // 1. 本金入账
        accountMapper.increaseBalance(account.getId(), principal);

        // 2. 记录本金流水
        TransactionLog log = new TransactionLog();
        log.setFromCardNo("AI_CREDIT_POOL");
        log.setToCardNo(account.getCardNumber());
        log.setCreateTime(LocalDateTime.now());
        log.setAmount(principal);
        log.setTransactionType("LOAN_IN"); // 借入本金
        log.setRemark("AI授信发放");
        transactionLogMapper.insert(log);

        BigDecimal interest = principal.multiply(new BigDecimal("0.05")); // 5% 利息

        TransactionLog interestLog = new TransactionLog();
        interestLog.setFromCardNo("AI_INTEREST_CALC");
        interestLog.setToCardNo(account.getCardNumber()); // 记在用户账上，增加负债
        interestLog.setCreateTime(LocalDateTime.now());
        interestLog.setAmount(interest);
        interestLog.setTransactionType("LOAN_INTEREST"); // 利息类型
        interestLog.setRemark("贷款利息(费率5%)");
        transactionLogMapper.insert(interestLog);

        // 4. 积分奖励 (仅正数有效)
        int loanPoints = principal.divide(new BigDecimal("1000"), 0, RoundingMode.DOWN).intValue() * 10;
        Customer customer = customerService.getById(userId);
        customer.setPoints((customer.getPoints() == null ? 0 : customer.getPoints()) + loanPoints);
        customerService.updateById(customer);

        return CommonResult.success("资金已入账。本金：" + principal + "，利息：" + interest);
    }

    /**
     * 3. 贷款还款接口
     */
    @PostMapping("/loan/repay")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> repayLoan(HttpServletRequest request, @RequestBody Map<String, Object> params) {
        Long userId = (Long) request.getAttribute("currentUserId");
        BigDecimal repayAmount = new BigDecimal(params.get("amount").toString());

        if (repayAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return CommonResult.failed("还款金额必须大于0");
        }

        Account account = accountService.getAccountByUserId(userId);

        // 1. 检查余额是否足够
        if (account.getBalance().compareTo(repayAmount) < 0) {
            return CommonResult.failed("账户余额不足，无法还款");
        }

        // 2. 扣除余额
        accountMapper.decreaseBalance(account.getId(), repayAmount);

        // 3. 记录还款流水
        TransactionLog log = new TransactionLog();
        log.setFromCardNo(account.getCardNumber());
        log.setToCardNo("AI_CREDIT_POOL");
        log.setCreateTime(LocalDateTime.now());
        log.setAmount(repayAmount);
        log.setTransactionType("LOAN_REPAY"); // 还款类型
        log.setRemark("归还信贷本息");
        transactionLogMapper.insert(log);

        return CommonResult.success("还款成功");
    }
    /**
     * 资金支付/转账接口：支持动态路由，并实时核算激励积分
     */
    @PostMapping("/transfer")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> executeTransfer(HttpServletRequest request, @RequestBody Map<String, Object> payload) {
        Long uid = (Long) request.getAttribute("currentUserId");
        String targetCard = String.valueOf(payload.get("toCardNo"));
        BigDecimal txAmount = new BigDecimal(payload.get("amount").toString());
        String secret = String.valueOf(payload.get("payPassword"));
        Integer mode = (Integer) payload.getOrDefault("isCrossBank", 0);

        // 调用业务层执行核心账务原子操作
        accountService.transfer(uid, targetCard, txAmount, secret, mode);

        // 忠诚度积分核算：按 100:1 比例换算
        int bonus = txAmount.divide(new BigDecimal("100"), 0, RoundingMode.DOWN).intValue();
        if (bonus > 0) {
            Customer c = customerService.getById(uid);
            c.setPoints(Optional.ofNullable(c.getPoints()).orElse(0) + bonus);
            customerService.updateById(c);
        }

        return CommonResult.success("划转指令受理成功，奖励积分: " + bonus);
    }

    /**
     * 往来账明细检索：双向检索本人名下所有借贷流水
     */
    @GetMapping("/records")
    public CommonResult<List<TransactionLog>> fetchTransactionHistory(HttpServletRequest request) {
        Long uid = (Long) request.getAttribute("currentUserId");
        Account acc = accountService.getAccountByUserId(uid);
        Assert.notNull(acc, "登录过期或账户不存在");

        return CommonResult.success(transactionLogMapper.selectList(Wrappers.lambdaQuery(TransactionLog.class)
                .and(w -> w.eq(TransactionLog::getFromCardNo, acc.getCardNumber())
                        .or()
                        .eq(TransactionLog::getToCardNo, acc.getCardNumber()))
                .orderByDesc(TransactionLog::getCreateTime)));
    }

    @GetMapping("/stat")
    public CommonResult<Map<String, Object>> fetchOperationalMetrics() {
        Map<String, Object> stat = new HashMap<>();
        BigDecimal sum = accountService.list().stream().map(Account::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        stat.put("totalBalance", sum);
        stat.put("customerCount", customerMapper.selectCount(null));
        stat.put("transCount", transactionLogMapper.selectCount(null));
        stat.put("trends", new int[]{150, 230, 224, 218, 135, 147, 260});
        return CommonResult.success(stat);
    }

    /**
     * 授信申请处理：集成AI评分系统及资金即时放款
     */
    @PostMapping("/loan")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> submitLoanApplication(HttpServletRequest request, @RequestBody Map<String, Object> args) {
        Long uid = (Long) request.getAttribute("currentUserId");
        BigDecimal reqAmt = new BigDecimal(args.get("amount").toString());

        // 触发风险准入模型进行综合评分
        int score = customerService.calculateAiCreditScore(uid);
        if (score < 600) return CommonResult.failed("准入评估未通过(分值:" + score + ")");

        // 动态授信额度控制
        BigDecimal topLimit = new BigDecimal(score).multiply(new BigDecimal("100"));
        if (reqAmt.compareTo(topLimit) > 0) return CommonResult.failed("申请额度突破授信上限");

        Account target = accountService.getAccountByUserId(uid);
        accountMapper.increaseBalance(target.getId(), reqAmt);

        // 产生专项信贷流水凭证
        TransactionLog logEntry = new TransactionLog();
        logEntry.setFromCardNo("AI_CREDIT_POOL");
        logEntry.setToCardNo(target.getCardNumber());
        logEntry.setCreateTime(LocalDateTime.now());
        logEntry.setAmount(reqAmt);
        logEntry.setTransactionType("LOAN_IN");
        logEntry.setRemark("AI授信自动放款 [信用分:" + score + "]");
        transactionLogMapper.insert(logEntry);

        // 专项奖励：按 1000:10 赠送高额积分
        int points = reqAmt.divide(new BigDecimal("1000"), 0, RoundingMode.DOWN).intValue() * 10;
        Customer c = customerService.getById(uid);
        c.setPoints(Optional.ofNullable(c.getPoints()).orElse(0) + points);
        customerService.updateById(c);

        return CommonResult.success("信贷资金已清算入账，获得奖励积分: " + points);
    }

    @GetMapping("/receipt/{logId}")
    public CommonResult<ReceiptVO> downloadDigitalReceipt(@PathVariable Long logId) {
        return CommonResult.success(accountService.getTransactionReceipt(logId));
    }


    /**
     *  办理定期存款
     */
    @PostMapping("/deposit/apply")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> applyDeposit(HttpServletRequest request, @RequestBody Map<String, Object> body) {
        Long uid = (Long) request.getAttribute("currentUserId");
        BigDecimal principal = new BigDecimal(body.get("amount").toString());

        if (principal.compareTo(BigDecimal.ZERO) <= 0) {
            return CommonResult.failed("存入金额必须大于0");
        }

        int term = Integer.parseInt(body.get("months").toString());
        Account acc = accountService.getAccountByUserId(uid);
        if (acc.getBalance().compareTo(principal) < 0) return CommonResult.failed("活期头寸不足");

        // 计算预期收益
        BigDecimal rate = term <= 3 ? new BigDecimal("0.016") : (term <= 12 ? new BigDecimal("0.021") : new BigDecimal("0.026"));
        BigDecimal forecast = principal.multiply(rate).multiply(new BigDecimal(term)).divide(new BigDecimal("12"), 2, RoundingMode.HALF_UP);

        // 1. 扣除活期余额
        accountMapper.decreaseBalance(acc.getId(), principal);

        // 2. 写入存单表
        Deposit contract = new Deposit();
        contract.setCustomerId(uid);
        contract.setAmount(principal);
        contract.setTermMonths(term);
        contract.setInterestRate(rate);
        contract.setExpectedInterest(forecast);
        contract.setStartDate(LocalDate.now());
        contract.setEndDate(LocalDate.now().plusMonths(term));
        contract.setStatus(1); //
        contract.setCreateTime(LocalDateTime.now());
        depositMapper.insert(contract);

        recordTransaction(acc.getCardNumber(), "TERM_POOL", principal, "SAVING_IN", "转入定期储蓄");

        return CommonResult.success("存单已开立，到期日: " + contract.getEndDate());
    }

    /**
     *  定期存单支取
     */
    @PostMapping("/deposit/withdraw")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> withdrawDeposit(HttpServletRequest request, @RequestBody Map<String, Object> body) {
        Long uid = (Long) request.getAttribute("currentUserId");
        Long depositId = Long.valueOf(body.get("id").toString());

        Deposit contract = depositMapper.selectById(depositId);
        if (contract == null || contract.getStatus() != 1) return CommonResult.failed("存单无效或已支取");

        Account acc = accountService.getAccountByUserId(uid);
        LocalDate now = LocalDate.now();
        BigDecimal finalAmount;

        if (now.isBefore(contract.getEndDate())) {
            // A. 提前支取：仅退还本金
            finalAmount = contract.getAmount();
            log.info("用户 {} 提前支取，利息作废", uid);
        } else {
            // B. 到期支取：本金 + 预期利息
            finalAmount = contract.getAmount().add(contract.getExpectedInterest());
            log.info("用户 {} 到期支取，利息已结算", uid);
        }

        // 1. 将资金打回活期余额
        accountMapper.increaseBalance(acc.getId(), finalAmount);

        // 2. 更新存单状态
        contract.setStatus(2); // 2: 已结清
        depositMapper.updateById(contract);

        // 3. 产生入账流水
        recordTransaction("TERM_POOL", acc.getCardNumber(), finalAmount, "SAVING_OUT", "定期存款支取");

        return CommonResult.success("支取成功，入账金额: ￥" + finalAmount);
    }

    private void recordTransaction(String from, String to, BigDecimal amt, String type, String remark) {
        TransactionLog tx = new TransactionLog();
        tx.setFromCardNo(from); tx.setToCardNo(to);
        tx.setAmount(amt); tx.setTransactionType(type);
        tx.setRemark(remark); tx.setCreateTime(LocalDateTime.now()); tx.setStatus("SUCCESS");
        transactionLogMapper.insert(tx);
    }


    @GetMapping("/deposit/my")
    public CommonResult<List<Deposit>> getMyDeposits(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("currentUserId");


        return CommonResult.success(depositMapper.selectList(
                Wrappers.lambdaQuery(Deposit.class)
                        .eq(Deposit::getCustomerId, userId)
                        .eq(Deposit::getStatus, 1)
                        .orderByDesc(Deposit::getCreateTime)
        ));
    }

    @PostMapping("/credit/apply")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> initCreditApplication(HttpServletRequest request) {
        Long uid = (Long) request.getAttribute("currentUserId");

        int score = customerService.calculateAiCreditScore(uid);
        if (score < 600) return CommonResult.failed("准入模型建议驳回申请");

        Integer exists = db.queryForObject("SELECT count(*) FROM t_credit_card WHERE customer_id = ?", Integer.class, uid);
        if (exists != null && exists > 0) return CommonResult.failed("您已持有同类型产品");

        String lv = score > 800 ? "白金卡" : "金卡";
        BigDecimal limit = score > 800 ? new BigDecimal("50000") : new BigDecimal("20000");
        String cardNo = "52" + (long)(Math.random() * 100000000000000L);

        db.update("INSERT INTO t_credit_card (customer_id, card_number, total_limit, card_type, status) VALUES (?, ?, ?, ?, 0)",
                uid, cardNo, limit, lv);

        return CommonResult.success("申请成功，进入柜面终审阶段");
    }

    @GetMapping("/credit/my")
    public CommonResult<Map<String, Object>> queryCreditStatus(HttpServletRequest request) {
        Long uid = (Long) request.getAttribute("currentUserId");
        try {
            return CommonResult.success(db.queryForMap("SELECT * FROM t_credit_card WHERE customer_id = ? LIMIT 1", uid));
        } catch (Exception e) {
            return CommonResult.success(null);
        }
    }

    @PostMapping("/credit/repay")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> executeBillRepayment(HttpServletRequest request, @RequestBody Map<String, Object> body) {
        Long uid = (Long) request.getAttribute("currentUserId");
        BigDecimal amt = new BigDecimal(body.get("amount").toString());
        Account acc = accountService.getAccountByUserId(uid);

        Assert.isTrue(acc.getBalance().compareTo(amt) >= 0, "扣款余额不足");

        accountMapper.decreaseBalance(acc.getId(), amt);
        db.update("UPDATE t_credit_card SET used_limit = used_limit - ? WHERE customer_id = ?", amt, uid);

        TransactionLog tx = new TransactionLog();
        tx.setFromCardNo(acc.getCardNumber()); tx.setToCardNo("CREDIT_CARD_REPAY");
        tx.setAmount(amt); tx.setTransactionType("REPAYMENT");
        tx.setRemark("清偿信用卡账单"); tx.setCreateTime(LocalDateTime.now());
        transactionLogMapper.insert(tx);

        return CommonResult.success("账单清偿完毕");
    }

    @PostMapping("/updatePayPassword")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> modifyAuthSecret(HttpServletRequest request, @RequestBody Map<String, String> body) {
        Long uid = (Long) request.getAttribute("currentUserId");
        String oldP = body.get("oldPayPassword");
        String newP = body.get("newPayPassword");

        if (Objects.isNull(newP) || !newP.matches("^\\d{6}$")) return CommonResult.failed("格式不合法");

        Account acc = accountService.getAccountByUserId(uid);
        if (!acc.getPassword().equals(cn.hutool.crypto.SecureUtil.md5(oldP))) return CommonResult.failed("原密验签失败");

        acc.setPassword(cn.hutool.crypto.SecureUtil.md5(newP));
        accountMapper.updateById(acc);
        return CommonResult.success("支付授权码更新成功");
    }

    @PostMapping("/credit/spend")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> simulatePosConsumption(HttpServletRequest request, @RequestBody Map<String, Object> body) {
        Long uid = (Long) request.getAttribute("currentUserId");
        BigDecimal amt = new BigDecimal(body.get("amount").toString());

        Map<String, Object> cc = db.queryForMap("SELECT * FROM t_credit_card WHERE customer_id = ? LIMIT 1", uid);
        BigDecimal limit = (BigDecimal) cc.get("total_limit");
        BigDecimal used = (BigDecimal) cc.get("used_limit");

        if (limit.subtract(used).compareTo(amt) < 0) return CommonResult.failed("可用额度告急");

        db.update("UPDATE t_credit_card SET used_limit = used_limit + ? WHERE customer_id = ?", amt, uid);

        TransactionLog tx = new TransactionLog();
        tx.setFromCardNo((String) cc.get("card_number")); tx.setToCardNo("MERCHANT_CENTER");
        tx.setAmount(amt); tx.setTransactionType("CC_SPEND");
        tx.setRemark("信用卡脱机消费"); tx.setCreateTime(LocalDateTime.now()); tx.setStatus("SUCCESS");
        transactionLogMapper.insert(tx);

        return CommonResult.success("消费扣款成功");
    }
}