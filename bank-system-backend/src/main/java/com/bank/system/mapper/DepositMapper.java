package com.bank.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bank.system.entity.Deposit;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface DepositMapper extends BaseMapper<Deposit> {
}