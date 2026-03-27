package com.bank.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bank.system.entity.Customer;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客户档案 Mapper 接口
 * 继承 BaseMapper 后，自动拥有 CRUD 能力
 */
@Mapper
public interface CustomerMapper extends BaseMapper<Customer> {
    // 如果后续有复杂的报表查询（比如查询某年龄段的高净值客户），可以在这里写自定义 SQL
}