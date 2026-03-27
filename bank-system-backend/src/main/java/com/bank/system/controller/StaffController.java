package com.bank.system.controller;

import com.bank.system.common.CommonResult;
import com.bank.system.entity.Account;
import com.bank.system.entity.TransactionLog;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.TransactionLogMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 柜面综合业务控制器
 * 职能：网点排队调度、现金凭证处理、账户权限变更、信贷准入审批
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/staff")
public class StaffController {

    private final AccountMapper accountMapper;
    private final TransactionLogMapper transactionLogMapper;
    private final JdbcTemplate dbPortal;
    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbcTemplate;
    private static final String QUEUE_TOTAL_KEY = "bank:queue:total";
    private static final String QUEUE_CURSOR_KEY = "bank:queue:current";

    /**
     * 网点呼号逻辑：分发下一个待办序列
     */
    @PostMapping("/counter/callNext")
    public CommonResult<Map<String, Object>> dispatchNextTicket() {
        String totalVal = redis.opsForValue().get(QUEUE_TOTAL_KEY);
        String currentVal = redis.opsForValue().get(QUEUE_CURSOR_KEY);

        long total = Optional.ofNullable(totalVal).map(Long::parseLong).orElse(0L);
        long current = Optional.ofNullable(currentVal).map(Long::parseLong).orElse(0L);

        if (current >= total) {
            return CommonResult.failed("当前网点无待办客户");
        }

        Long sequence = redis.opsForValue().increment(QUEUE_CURSOR_KEY);

        Map<String, Object> payload = new HashMap<>();
        payload.put("callNum", "A" + String.format("%03d", sequence));
        payload.put("waitingLeft", total - sequence);

        return CommonResult.success(payload);
    }

    /**
     * 柜面账务：现金存款
     */
    @PostMapping("/counter/deposit")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> processCashDeposit(HttpServletRequest request, @RequestBody Map<String, Object> payload) {
        String card = String.valueOf(payload.get("cardNo"));
        BigDecimal val = new BigDecimal(payload.get("amount").toString());

        Account profile = findAccountByCard(card);
        Assert.notNull(profile, "操作失败：检索不到目标卡号信息");

        accountMapper.increaseBalance(profile.getId(), val);
        persistTellerAudit(card, val, "CASH_IN", "柜台现金存入核销");

        // 记录审计日志
        writeAuditLog(request, "柜面现金存款: " + card + " | 金额: " + val);

        return CommonResult.success("现金存入账务处理完成");
    }

    /**
     * 柜面账务：现金取款
     */
    @PostMapping("/counter/withdraw")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> processCashWithdraw(HttpServletRequest request, @RequestBody Map<String, Object> payload) {
        String card = String.valueOf(payload.get("cardNo"));
        BigDecimal val = new BigDecimal(payload.get("amount").toString());

        Account profile = findAccountByCard(card);
        Assert.notNull(profile, "目标卡号不存在");
        Assert.isTrue(profile.getBalance().compareTo(val) >= 0, "账户头寸不足，拒绝取款请求");

        accountMapper.decreaseBalance(profile.getId(), val);
        persistTellerAudit(card, val, "CASH_OUT", "柜台支取现金核销");

        // 记录审计日志
        writeAuditLog(request, "柜面现金支取: " + card + " | 金额: " + val);

        return CommonResult.success("现金取款账务处理完成");
    }

    /**
     * 账户管控：修改账户状态
     */
    @PostMapping("/account/updateStatus")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> modifyAccountState(HttpServletRequest request, @RequestBody Map<String, Object> payload) {
        Long aid = Long.valueOf(payload.get("id").toString());
        Integer stateCode = (Integer) payload.get("status");

        Account target = accountMapper.selectById(aid);
        Assert.notNull(target, "目标账户缺失");

        target.setStatus(stateCode);
        accountMapper.updateById(target);

        String bizDesc = switch (stateCode) {
            case 1 -> "恢复账户激活状态";
            case 3 -> "执行柜面强制冻结";
            default -> "变更账户管控等级";
        };
        writeAuditLog(request, bizDesc + " | 目标卡号: " + target.getCardNumber());

        return CommonResult.success("柜面权限变更指令执行成功");
    }

    /**
     * 信用卡准入审批
     */
    @PostMapping("/credit/approve")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> executeCreditDecision(HttpServletRequest request, @RequestBody Map<String, Object> payload) {
        Long appId = Long.valueOf(payload.get("id").toString());
        Integer decision = Integer.valueOf(payload.get("decision").toString());

        int rows = dbPortal.update("UPDATE t_credit_card SET status = ? WHERE id = ?", decision, appId);

        if (rows > 0) {
            String opType = (decision == 1) ? "批准信用卡核发" : "驳回信用卡申请";

            writeAuditLog(request, opType + " | 申请单ID: " + appId);

            return CommonResult.success((decision == 1) ? "审批通过，额度已激活" : "准入申请已驳回");
        }
        return CommonResult.failed("准入指令执行异常");
    }

    /**
     * 私有工具：统一全量审计写入
     */
    private void writeAuditLog(HttpServletRequest request, String operation) {
        try {
            Long opId = (Long) request.getAttribute("currentUserId");
            String ip = request.getRemoteAddr();
            String method = request.getMethod();

            String sql = "INSERT INTO t_audit_log (user_id, operation, method, ip, create_time) VALUES (?, ?, ?, ?, NOW())";
            dbPortal.update(sql, opId, "[柜员操作]" + operation, method, ip);
            log.info("审计存证成功：{} | 操作员：{}", operation, opId);
        } catch (Exception e) {
            log.error("审计归档异常：{}", e.getMessage());
        }
    }

    /**
     * 内部审计：持久化柜面操作流水
     */
    private void persistTellerAudit(String card, BigDecimal amount, String bizType, String note) {
        TransactionLog auditEntry = new TransactionLog();
        auditEntry.setFromCardNo("TELLER_CASH_BOX");
        auditEntry.setToCardNo(card);
        auditEntry.setAmount(amount);
        auditEntry.setTransactionType(bizType);
        auditEntry.setRemark(note);
        auditEntry.setStatus("SUCCESS");
        auditEntry.setCreateTime(LocalDateTime.now());
        transactionLogMapper.insert(auditEntry);
    }

    private Account findAccountByCard(String cardNo) {
        return accountMapper.selectOne(Wrappers.lambdaQuery(Account.class).eq(Account::getCardNumber, cardNo));
    }

    @GetMapping("/credit/pending")
    public CommonResult<List<Map<String, Object>>> queryAwaitingApproval() {
        String querySql = "SELECT c.real_name, c.phone, cc.* FROM t_credit_card cc " +
                "INNER JOIN t_customer c ON cc.customer_id = c.id WHERE cc.status = 0";
        return CommonResult.success(dbPortal.queryForList(querySql));
    }
    /**
     * 异常风险监控：检索触发风控规则的账户
     * 规则：余额 > 50万 或 账户状态非正常
     */
    @GetMapping("/risk/list")
    public CommonResult<List<Map<String, Object>>> getRiskMonitorData() {
        // 真实业务逻辑：关联查询客户信息与风险账户
        String sql = "SELECT c.real_name, a.id, a.card_number, a.balance, a.status " +
                "FROM t_account a " +
                "JOIN t_customer c ON a.customer_id = c.id " +
                "WHERE a.status != 1 OR a.balance > 500000 " +
                "ORDER BY a.balance DESC";

        List<Map<String, Object>> risks = dbPortal.queryForList(sql);
        log.info("提取风险预警数据：已捕获 {} 条嫌疑记录", risks.size());
        return CommonResult.success(risks);
    }
}