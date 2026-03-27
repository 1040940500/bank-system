package com.bank.system.service.impl;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.crypto.SecureUtil;
import com.bank.system.entity.Account;
import com.bank.system.entity.Customer;
import com.bank.system.entity.dto.CustomerRegisterDTO;
import com.bank.system.entity.dto.LoginDTO;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.CustomerMapper;
import com.bank.system.service.CustomerService;
import com.bank.system.utils.BankCardUtils;
import com.bank.system.utils.JwtUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 客户档案与账务服务实现层
 * 职能：处理新客准入(KYC)、身份鉴权、AI征信评估模型
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerServiceImpl extends ServiceImpl<CustomerMapper, Customer> implements CustomerService {

    private final AccountMapper accountMapper;
    private final StringRedisTemplate redisTemplate;
    private final JdbcTemplate db;

    /**
     * 业务流程：新客开户注册
     * 动作：创建主体档案 -> 配发唯一核心卡号 -> 建立资金账户
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String registerCustomer(CustomerRegisterDTO dto) {
        // 1. 档案构建：将入参传输对象转换为持久化实体
        Customer profile = new Customer();
        BeanUtils.copyProperties(dto, profile);
        profile.setPassword(SecureUtil.md5(dto.getPassword()));
        profile.setCustomerNo("CUST" + RandomUtil.randomNumbers(8));
        profile.setRole(1); // 默认客户权限
        this.save(profile);

        // 2. 核心账务建立：为新主体配发唯一银行卡凭证
        Account ledger = new Account();
        ledger.setCustomerId(profile.getId());
        ledger.setCardNumber(BankCardUtils.generateCardNumber());
        ledger.setPassword(SecureUtil.md5("123456")); // 初始默认核验密码
        ledger.setBalance(BigDecimal.ZERO);
        ledger.setStatus(1); // 状态设为激活
        accountMapper.insert(ledger);

        log.info("新客开户完成，关联卡号: {}", ledger.getCardNumber());
        return ledger.getCardNumber();
    }

    /**
     * 客户身份校验逻辑
     */
    @Override
    public Map<String, Object> login(LoginDTO dto) {
        String captchaKey = "captcha:" + dto.getCaptchaUuid();
        String cachedCode = redisTemplate.opsForValue().get(captchaKey);

        // 使用防御性编程替代简单的 null 判断
        Assert.isTrue(cachedCode != null && cachedCode.equalsIgnoreCase(dto.getCaptchaCode()), "图形验证码错误或已失效");

        Customer profile = Optional.ofNullable(this.getOne(Wrappers.lambdaQuery(Customer.class)
                        .eq(Customer::getPhone, dto.getPhone())))
                .orElseThrow(() -> new RuntimeException("该手机号尚未开户"));

        if (!profile.getPassword().equals(SecureUtil.md5(dto.getPassword()))) {
            throw new RuntimeException("访问凭证校验不匹配");
        }

        // 颁发安全令牌
        String token = JwtUtils.generateToken(profile.getId(), profile.getPhone());
        redisTemplate.delete(captchaKey);

        Map<String, Object> sessionPayload = new HashMap<>();
        sessionPayload.put("token", token);
        sessionPayload.put("realName", profile.getRealName());
        sessionPayload.put("phone", profile.getPhone());
        sessionPayload.put("role", profile.getRole());
        return sessionPayload;
    }

    /**
     * 智能征信风险评估引擎
     * 基于客户全生命周期数据进行加权评分
     */
    @Override
    public int calculateAiCreditScore(Long customerId) {
        Customer profile = this.getById(customerId);
        Account ledger = accountMapper.selectOne(Wrappers.lambdaQuery(Account.class)
                .eq(Account::getCustomerId, customerId).last("LIMIT 1"));

        int baseScore = 500;
        // 执行各维度的加权得分核算
        int totalScore = baseScore
                + calculateAssetBonus(ledger)
                + calculateTransactionActiveScore(ledger)
                - calculateCompliancePenalty(ledger)
                + calculateBackgroundBonus(profile);

        // 归一化得分限制区间 [300, 950]
        return Math.max(300, Math.min(950, totalScore));
    }


    private int calculateAssetBonus(Account ledger) {
        if (ledger == null || ledger.getBalance().compareTo(BigDecimal.ZERO) <= 0) return 0;
        int bonus = ledger.getBalance().divide(new BigDecimal("10000"), 0, RoundingMode.DOWN).intValue() * 15;
        return Math.min(bonus, 200);
    }

    private int calculateTransactionActiveScore(Account ledger) {
        if (ledger == null) return 0;
        String sql = "SELECT COUNT(*) FROM t_transaction_log WHERE from_card_no = ? AND create_time > DATE_SUB(NOW(), INTERVAL 30 DAY)";
        Integer activeTimes = db.queryForObject(sql, Integer.class, ledger.getCardNumber());
        return Math.min(Optional.ofNullable(activeTimes).orElse(0) * 5, 100);
    }

    private int calculateCompliancePenalty(Account ledger) {
        return (ledger != null && ledger.getStatus() != 1) ? 150 : 0;
    }

    private int calculateBackgroundBonus(Customer profile) {
        int bonus = 0;
        if (profile != null) {
            String job = profile.getOccupation();
            if ("公务员/教师".equals(job) || "国有企业员工".equals(job)) bonus += 100;
            if (profile.getAnnualIncome() != null && profile.getAnnualIncome().compareTo(new BigDecimal("20")) >= 0) bonus += 50;
        }
        return bonus;
    }
}