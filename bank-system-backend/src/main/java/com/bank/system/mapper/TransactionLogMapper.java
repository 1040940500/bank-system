package com.bank.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bank.system.entity.TransactionLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TransactionLogMapper extends BaseMapper<TransactionLog> {
}