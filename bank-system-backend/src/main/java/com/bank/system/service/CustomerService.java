package com.bank.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.bank.system.entity.Customer;
import com.bank.system.entity.dto.CustomerRegisterDTO;
import com.bank.system.entity.dto.LoginDTO;
import java.util.Map;

public interface CustomerService extends IService<Customer> {
    // 定义开户方法
    // 修改返回值类型为 String
    String registerCustomer(CustomerRegisterDTO dto);
    Map<String, Object> login(LoginDTO loginDTO);
    /**
     * 基于AI模型的信用分评估
     * @param customerId 客户ID
     * @return 信用分 (300-900)
     */
    int calculateAiCreditScore(Long customerId);

}