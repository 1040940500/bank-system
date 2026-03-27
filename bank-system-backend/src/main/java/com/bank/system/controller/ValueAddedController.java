package com.bank.system.controller;

import com.bank.system.common.CommonResult;
import com.bank.system.entity.Account;
import com.bank.system.entity.Customer;
import com.bank.system.entity.TransactionLog;
import com.bank.system.mapper.AccountMapper;
import com.bank.system.mapper.CustomerMapper;
import com.bank.system.mapper.TransactionLogMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/service")
public class ValueAddedController {

    private final JdbcTemplate dbPortal;
    private final CustomerMapper customerMapper;
    private final AccountMapper accountMapper;
    private final TransactionLogMapper logMapper;
    private final StringRedisTemplate redis;

    private static final String QUEUE_TOTAL_POOL = "bank:queue:total";
    private static final String QUEUE_CURSOR_POOL = "bank:queue:current";

    @GetMapping("/products")
    public CommonResult<List<Map<String, Object>>> fetchMarketProducts() {
        String sql = "SELECT * FROM t_product";
        return CommonResult.success(dbPortal.queryForList(sql));
    }

    @PostMapping("/appoint")
    public CommonResult<Map<String, Object>> generateQueueTicket(HttpServletRequest request) {
        Long ticketSequence = redis.opsForValue().increment(QUEUE_TOTAL_POOL);
        redis.expire(QUEUE_TOTAL_POOL, 24, TimeUnit.HOURS);

        String cursorRaw = redis.opsForValue().get(QUEUE_CURSOR_POOL);
        long activePointer = Optional.ofNullable(cursorRaw).map(Long::parseLong).orElse(0L);
        long headCount = Math.max(0, (ticketSequence - 1) - activePointer);

        Map<String, Object> voucher = new HashMap<>();
        voucher.put("queueNum", String.format("A%03d", ticketSequence));
        voucher.put("waitingCount", headCount);
        voucher.put("branch", "总行营业部财富中心");

        return CommonResult.success(voucher);
    }

    @PostMapping("/points/exchange")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> redeemLoyaltyGift(HttpServletRequest request, @RequestBody Map<String, Object> payload) {
        final Long uid = (Long) request.getAttribute("currentUserId");

        if (payload.get("points") == null) return CommonResult.failed("参数缺失");

        Integer points = Integer.parseInt(payload.get("points").toString());
        String giftName = payload.containsKey("giftName") ? payload.get("giftName").toString()
                : (points >= 1000 ? "星巴克代金券" : "50元话费充值卡");

        Customer member = customerMapper.selectById(uid);
        int balance = Optional.ofNullable(member).map(Customer::getPoints).orElse(0);

        if (balance < points) {
            return CommonResult.failed("积分额度不足，当前仅余: " + balance);
        }

        member.setPoints(balance - points);
        customerMapper.updateById(member);

        String sql = "INSERT INTO t_card_pack (user_id, item_name, item_type, status) VALUES (?, ?, 'COUPON', 0)";
        dbPortal.update(sql, uid, giftName);

        return CommonResult.success("兑换成功！[" + giftName + "] 已存入您的个人卡包");
    }

    @GetMapping("/pack/list")
    public CommonResult<List<Map<String, Object>>> getMyPack(HttpServletRequest request) {
        Long uid = (Long) request.getAttribute("currentUserId");
        String sql = "SELECT * FROM t_card_pack WHERE user_id = ? AND status = 0 ORDER BY create_time DESC";
        return CommonResult.success(dbPortal.queryForList(sql, uid));
    }

    @PostMapping("/pack/use")
    public CommonResult<String> useGift(@RequestBody Map<String, Object> params) {
        Long id = Long.valueOf(params.get("id").toString());
        dbPortal.update("UPDATE t_card_pack SET status = 1 WHERE id = ?", id);
        return CommonResult.success("核销成功，正在跳转第三方服务...");
    }


    @PostMapping("/wealth/buy")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> buyProduct(HttpServletRequest request, @RequestBody Map<String, Object> params) {
        Long uid = (Long) request.getAttribute("currentUserId");

        Object rateObj = params.get("rate");
        if (rateObj == null) rateObj = params.get("yield_rate");

        if (params.get("amount") == null || rateObj == null) {
            return CommonResult.failed("交易参数缺失");
        }

        BigDecimal amt = new BigDecimal(params.get("amount").toString());
        String name = (String) params.get("name");
        BigDecimal rate = new BigDecimal(rateObj.toString());

        Account acc = accountMapper.selectOne(Wrappers.lambdaQuery(Account.class).eq(Account::getCustomerId, uid).last("LIMIT 1"));
        if (acc.getBalance().compareTo(amt) < 0) return CommonResult.failed("活期余额不足以支付认购款");

        accountMapper.decreaseBalance(acc.getId(), amt);

        String sql = "INSERT INTO t_investment (user_id, product_name, amount, yield_rate, status) VALUES (?, ?, ?, ?, 1)";
        dbPortal.update(sql, uid, name, amt, rate);

        TransactionLog log = new TransactionLog();
        log.setFromCardNo(acc.getCardNumber());
        log.setToCardNo("WEALTH_CENTER");
        log.setAmount(amt);
        log.setTransactionType("TRANSFER");
        log.setRemark("认购理财: " + name);
        log.setCreateTime(LocalDateTime.now());
        log.setStatus("SUCCESS");
        logMapper.insert(log);

        return CommonResult.success("认购成功，资产已转入理财持仓");
    }

    @GetMapping("/wealth/my")
    public CommonResult<List<Map<String, Object>>> getMyInvestment(HttpServletRequest request) {
        Long uid = (Long) request.getAttribute("currentUserId");
        String sql = "SELECT * FROM t_investment WHERE user_id = ? AND status = 1";
        return CommonResult.success(dbPortal.queryForList(sql, uid));
    }

    @PostMapping("/wealth/redeem")
    @Transactional(rollbackFor = Exception.class)
    public CommonResult<String> redeem(HttpServletRequest request, @RequestBody Map<String, Object> params) {
        Long investId = Long.valueOf(params.get("id").toString());
        Map<String, Object> invest = dbPortal.queryForMap("SELECT * FROM t_investment WHERE id = ?", investId);

        BigDecimal principal = (BigDecimal) invest.get("amount");
        BigDecimal profit = principal.multiply(new BigDecimal("0.0001"));
        BigDecimal totalReturn = principal.add(profit);

        Long uid = (Long) request.getAttribute("currentUserId");
        Account acc = accountMapper.selectOne(Wrappers.lambdaQuery(Account.class).eq(Account::getCustomerId, uid).last("LIMIT 1"));

        accountMapper.increaseBalance(acc.getId(), totalReturn);

        dbPortal.update("UPDATE t_investment SET status = 2 WHERE id = ?", investId);

        TransactionLog log = new TransactionLog();
        log.setFromCardNo("WEALTH_CENTER");
        log.setToCardNo(acc.getCardNumber());
        log.setAmount(totalReturn);
        log.setTransactionType("TRANSFER");
        log.setRemark("理财赎回本息入账");
        log.setCreateTime(LocalDateTime.now());
        log.setStatus("SUCCESS");
        logMapper.insert(log);

        return CommonResult.success("赎回成功！本金及收益共 ￥" + totalReturn + " 已转入活期");
    }
}