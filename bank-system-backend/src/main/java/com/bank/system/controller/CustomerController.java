package com.bank.system.controller;

import cn.hutool.crypto.SecureUtil;
import com.bank.system.common.CommonResult;
import com.bank.system.entity.Customer;
import com.bank.system.entity.dto.CustomerRegisterDTO;
import com.bank.system.service.CustomerService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

/**
 * 客户资料及核心账户开立调度中心
 * 核心职能：KYC实名认证、登录凭证维护、合规性审计日志
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/customer")
public class CustomerController {

    private final CustomerService customerService;
    private final JdbcTemplate dbPortal;

    /**
     * 新客户准入及开户
     * 执行流程：合规性审查 -> 自动分发核心卡号 -> 记录开户轨迹
     */
    @PostMapping("/register")
    public CommonResult<String> register(HttpServletRequest request, @RequestBody CustomerRegisterDTO registerInfo) {
        // 1. 提交核心业务层处理开户流程，并获取下发的唯一金融卡号
        String issuedCardNo = customerService.registerCustomer(registerInfo);

        // 2. 定位新生成的主体信息以完善审计追踪
        Customer member = customerService.getOne(new LambdaQueryWrapper<Customer>()
                .eq(Customer::getPhone, registerInfo.getPhone()));

        if (member != null) {
            String trackMemo = String.format("线上渠道开户成功。客户: [%s], 系统配发卡号: %s",
                    registerInfo.getRealName(), issuedCardNo);

            // 异步化审计思想
            this.recordSecurityAudit(member.getId(), trackMemo, request);
        }

        return CommonResult.success(issuedCardNo, "账户开立成功，该卡号为您在系统的唯一身份标识");
    }

    /**
     * 核心服务可用性心跳检测
     */
    @GetMapping("/hello")
    public CommonResult<String> checkServiceHealth() {
        return CommonResult.success("Bank Core Services Status: Healthy");
    }

    /**
     * 登录访问凭证（密码）更替
     * 安全要求：执行原凭证MD5摘要核验，新凭证需满足最小长度规范
     */
    @PostMapping("/updatePassword")
    public CommonResult<String> updatePassword(HttpServletRequest request, @RequestBody Map<String, String> requestData) {
        // 1. 解析请求上下文中的身份令牌
        final Long principalId = (Long) request.getAttribute("currentUserId");
        String currentPlainPwd = requestData.get("oldPassword");
        String targetPlainPwd = requestData.get("newPassword");

        // 2. 参数健壮性校验
        Assert.isTrue(targetPlainPwd != null && targetPlainPwd.length() >= 8, "新密码强度不足，至少需8位");

        // 3. 校验现有凭证的合法性
        Customer currentMember = customerService.getById(principalId);

        // 采用 Optional 模式进行空值及密码匹配过滤
        boolean isMatch = Optional.ofNullable(currentMember)
                .map(Customer::getPassword)
                .filter(storedPwd -> storedPwd.equals(SecureUtil.md5(currentPlainPwd)))
                .isPresent();

        if (!isMatch) {
            return CommonResult.failed("原访问凭证校验未通过");
        }

        // 4. 更新散列后的新凭证并记录审计事件
        currentMember.setPassword(SecureUtil.md5(targetPlainPwd));
        customerService.updateById(currentMember);

        this.recordSecurityAudit(principalId, "变更登录访问凭证", request);

        return CommonResult.success("修改成功，新凭证已生效");
    }

    /**
     * 内部安全审计日志持久化
     * 记录要素：操作主体、业务内容、请求链路标识
     */
    private void recordSecurityAudit(Long actorId, String event, HttpServletRequest request) {
        try {
            // 提取物理链路信息
            String remoteIp = Optional.ofNullable(request).map(HttpServletRequest::getRemoteAddr).orElse("INTERNAL");
            String httpMethod = Optional.ofNullable(request).map(HttpServletRequest::getMethod).orElse("N/A");

            String insertSql = "INSERT INTO t_audit_log (user_id, operation, method, ip) VALUES (?, ?, ?, ?)";
            dbPortal.update(insertSql, actorId, event, httpMethod, remoteIp);
        } catch (Exception ex) {
            // 审计日志属于旁路逻辑，不应中断主交易流
            log.error("Security Audit Log Failure: {}", ex.getMessage());
        }
    }
}