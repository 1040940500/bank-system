package com.bank.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bank.system.entity.Account;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/**
 * 账户资金 Mapper 接口
 */
@Mapper
public interface AccountMapper extends BaseMapper<Account> {

    /**
     * 核心业务：原子性扣减余额 (用于转账、取款)
     * 只有当 余额 >= 扣减金额 时才执行更新，利用数据库行锁防止余额扣成负数
     *
     * @param accountId 账户ID
     * @param amount    扣减金额
     * @return 影响行数 (1=成功, 0=余额不足或失败)
     */
    @Update("UPDATE t_account SET balance = balance - #{amount} WHERE id = #{accountId} AND balance >= #{amount}")
    int decreaseBalance(@Param("accountId") Long accountId, @Param("amount") BigDecimal amount);

    /**
     * 核心业务：增加余额 (用于存款、收到转账)
     */
    @Update("UPDATE t_account SET balance = balance + #{amount} WHERE id = #{accountId}")
    int increaseBalance(@Param("accountId") Long accountId, @Param("amount") BigDecimal amount);
}