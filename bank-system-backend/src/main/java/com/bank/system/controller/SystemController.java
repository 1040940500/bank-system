package com.bank.system.controller;

import com.bank.system.common.CommonResult;
import com.bank.system.entity.Account;
import com.bank.system.entity.Customer;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.CustomerMapper;
import com.bank.system.mapper.TransactionLogMapper;
import com.bank.system.task.SettlementTask;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 银行核心管理后台控制器
 * 职能：全行运营监控、系统参数配置、离线清算引擎调度、安全审计及权限治理
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/system")
public class SystemController {

    private final AccountMapper accountMapper;
    private final CustomerMapper customerMapper;
    private final TransactionLogMapper logMapper;
    private final JdbcTemplate portal;
    private final SettlementTask batchEngine;

    /**
     * 运营态势大屏：聚合资金池、信贷风险暴露面及交易趋势
     */
    @GetMapping({"/stat/overview", "/admin/stat"})
    public CommonResult<Map<String, Object>> getDashboardMetrics() {
        Map<String, Object> metrics = new HashMap<>();

        // A. 财务核心指标：存款总规模与信贷敞口
        BigDecimal vaultAssets = accountMapper.selectList(null).stream()
                .map(Account::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);

        String loanSql = "SELECT IFNULL(SUM(amount), 0) FROM t_transaction_log WHERE transaction_type = 'LOAN_IN'";
        BigDecimal loanExposure = portal.queryForObject(loanSql, BigDecimal.class);

        // B. 安全预警：24小时内审计拦截数
        String alertSql = "SELECT COUNT(*) FROM t_audit_log WHERE create_time > DATE_SUB(NOW(), INTERVAL 1 DAY)";
        Integer recentAlerts = portal.queryForObject(alertSql, Integer.class);

        metrics.put("totalBalance", vaultAssets);
        metrics.put("totalLoans", loanExposure);
        metrics.put("alertCount", recentAlerts);
        metrics.put("customerCount", customerMapper.selectCount(null));
        metrics.put("transCount", logMapper.selectCount(null));

        // C. 账户生命周期分布图 (饼图数据转化)
        appendAccountStatusDistribution(metrics);

        // D. 交易吞吐量时序分析 (近7日)
        appendTransactionTrend(metrics);

        return CommonResult.success(metrics);
    }

    /**
     * 获取全行利率及业务配置参数
     */
    @GetMapping("/config/rates")
    public CommonResult<List<Map<String, Object>>> fetchSystemConfigs() {
        String query = "SELECT config_key as configKey, config_value as configValue, description FROM t_sys_config";
        return CommonResult.success(portal.queryForList(query));
    }

    /**
     * 修改全局业务参数
     */
    @PostMapping("/config/update")
    public CommonResult<String> modifySystemParameter(@RequestBody Map<String, String> payload) {
        portal.update("UPDATE t_sys_config SET config_value = ? WHERE config_key = ?",
                payload.get("value"), payload.get("key"));
        log.warn("全行系统参数变更：{} -> {}", payload.get("key"), payload.get("value"));
        return CommonResult.success("业务配置已即时同步");
    }

    /**
     * 手动触发日终清算批处理引擎
     */
    @PostMapping("/engine/run")
    public CommonResult<String> triggerManualBatchJob() {
        // 执行利息核算及账务轧差逻辑
        batchEngine.executeDailyInterestCycle();

        portal.update("UPDATE t_sys_config SET config_value = NOW() WHERE config_key = 'LAST_BATCH_TIME'");
        log.info("管理端执行：手动触发全行日终结算流水");
        return CommonResult.success("日终跑批作业已成功挂起执行");
    }

    /**
     * RBAC 治理：调整用户岗位/角色权限
     */
    @PostMapping("/user/role")
    public CommonResult<String> modifyUserPermission(@RequestBody Map<String, Object> payload) {
        Long targetId = Long.valueOf(payload.get("id").toString());
        Integer targetRole = (Integer) payload.get("role");

        Customer member = customerMapper.selectById(targetId);
        Assert.notNull(member, "目标用户主体不存在");

        member.setRole(targetRole);
        customerMapper.updateById(member);
        return CommonResult.success("用户访问权限已重置");
    }

    /**
     * 异常监管列表：多表联查账户全量视图
     */
    @GetMapping({"/accounts", "/admin/accounts"})
    public CommonResult<List<Map<String, Object>>> queryAccountOversight() {
        String sql = "SELECT c.id as user_id, c.real_name, c.phone, c.role, a.id as id, a.card_number, a.balance, a.status " +
                "FROM t_customer c LEFT JOIN t_account a ON c.id = a.customer_id";
        return CommonResult.success(portal.queryForList(sql));
    }

    /**
     * 安全审计历史追踪
     */
    @GetMapping({"/audits", "/admin/audits"})
    public CommonResult<List<Map<String, Object>>> fetchAuditHistory() {
        String sql = "SELECT * FROM t_audit_log ORDER BY create_time DESC LIMIT 100";
        return CommonResult.success(portal.queryForList(sql));
    }

    /**
     * 管理端强制干预：账户状态管控
     */
    @PostMapping({"/account/status", "/admin/account/status"})
    public CommonResult<String> executeAccountStateControl(@RequestBody Map<String, Object> payload) {
        Long targetId = Long.valueOf(payload.get("id").toString());
        Integer nextStatus = Integer.valueOf(payload.get("status").toString());

        Account target = accountMapper.selectById(targetId);
        if (target != null) {
            target.setStatus(nextStatus);
            accountMapper.updateById(target);
            log.warn("监管干预：账户 {} 状态变更为 {}", target.getCardNumber(), nextStatus);
            return CommonResult.success("指令已下达，账户状态已变更");
        }
        return CommonResult.failed("无效的账户标识");
    }


    private void appendAccountStatusDistribution(Map<String, Object> metrics) {
        String sql = "SELECT status, COUNT(*) as qty FROM t_account GROUP BY status";
        List<Map<String, Object>> rows = portal.queryForList(sql);

        Map<Integer, Long> distribution = rows.stream().collect(Collectors.toMap(
                r -> (Integer) r.get("status"),
                r -> (Long) r.get("qty")
        ));

        metrics.put("statNormal", distribution.getOrDefault(1, 0L));
        metrics.put("statLost", distribution.getOrDefault(2, 0L));
        metrics.put("statFrozen", distribution.getOrDefault(3, 0L));
    }

    private void appendTransactionTrend(Map<String, Object> metrics) {
        List<String> x = new ArrayList<>();
        List<Long> y = new ArrayList<>();
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("MM-dd");
        LocalDate today = LocalDate.now();

        String sql = "SELECT DATE_FORMAT(create_time, '%m-%d') as dt, COUNT(*) as cnt " +
                "FROM t_transaction_log WHERE create_time >= DATE_SUB(CURDATE(), INTERVAL 6 DAY) " +
                "GROUP BY dt";

        Map<String, Long> rawData = portal.queryForList(sql).stream().collect(Collectors.toMap(
                r -> r.get("dt").toString(),
                r -> ((Number) r.get("cnt")).longValue()
        ));

        for (int i = 6; i >= 0; i--) {
            String key = today.minusDays(i).format(dtf);
            x.add(key);
            y.add(rawData.getOrDefault(key, 0L));
        }
        metrics.put("trendX", x);
        metrics.put("trendY", y);
    }
}