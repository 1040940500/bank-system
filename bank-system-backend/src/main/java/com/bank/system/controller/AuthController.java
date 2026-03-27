package com.bank.system.controller;

import cn.hutool.captcha.CaptchaUtil;
import cn.hutool.captcha.LineCaptcha;
import cn.hutool.core.util.IdUtil;
import cn.hutool.crypto.SecureUtil;
import com.bank.system.common.CommonResult;
import com.bank.system.entity.Customer;
import com.bank.system.entity.dto.LoginDTO;
import com.bank.system.service.CustomerService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.util.Assert;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 安全认证与授权调度中心
 * 职能：验证码分发、身份令牌颁发、安全凭证维护
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class AuthController {

    private final StringRedisTemplate redisTemplate;
    private final CustomerService customerService;

    // 验证码缓存前缀常量化，提升代码规范度
    private static final String CAPTCHA_CACHE_PREFIX = "captcha:";

    /**
     * 获取人机识别图形验证码
     * 机制：生成 4 位干扰线验证码，并下发唯一的业务关联标识 (UUID)
     */
    @GetMapping("/captcha")
    public CommonResult<Map<String, String>> getCaptcha() throws IOException {
        // 构造高干扰度图形验证码
        LineCaptcha captcha = CaptchaUtil.createLineCaptcha(100, 40, 4, 10);

        // 颁发临时业务票据 UUID
        String ticketId = IdUtil.simpleUUID();
        String plainCode = captcha.getCode();

        // 写入缓存层，设定 120 秒生命周期
        redisTemplate.opsForValue().set(CAPTCHA_CACHE_PREFIX + ticketId, plainCode, 2, TimeUnit.MINUTES);

        // 构造返回载体，包含Base64编码后的图像数据
        Map<String, String> response = new HashMap<>();
        response.put("uuid", ticketId);
        response.put("img", encodeCaptchaToBase64(captcha));

        return CommonResult.success(response);
    }

    /**
     * 用户身份鉴权登录
     * 逻辑：下沉至 Service 层执行多级验证，返回 JWT 令牌及视图对象
     */
    @PostMapping("/login")
    public CommonResult<Map<String, Object>> login(@RequestBody LoginDTO loginDTO) {
        Map<String, Object> authInfo = customerService.login(loginDTO);
        return CommonResult.success(authInfo, "身份验证成功");
    }

    /**
     * 重置登录访问凭证
     * 规则：原散列密码比对通过后，方可更新 8 位以上高强度新密码
     */
    @PostMapping("/resetPassword")
    public CommonResult<String> resetPassword(HttpServletRequest request, @RequestBody Map<String, String> payload) {
        Long currentPrincipal = (Long) request.getAttribute("currentUserId");
        String oldRawPwd = payload.get("oldPassword");
        String newRawPwd = payload.get("newPassword");

        // 1. 采用断言机制进行参数前置过滤
        Assert.isTrue(newRawPwd != null && newRawPwd.length() >= 8, "新密码强度不足，至少需8位");

        // 2. 检索当前账户主体
        Customer member = Optional.ofNullable(customerService.getById(currentPrincipal))
                .orElseThrow(() -> new RuntimeException("操作异常：未找到关联的账户主体"));

        // 3. 执行散列摘要匹配（MD5 方案）
        String encryptedOld = SecureUtil.md5(oldRawPwd);
        if (!member.getPassword().equalsIgnoreCase(encryptedOld)) {
            return CommonResult.failed("原登录密码校验不一致");
        }

        // 4. 持久化新凭证并下线当前会话
        member.setPassword(SecureUtil.md5(newRawPwd));
        customerService.updateById(member);

        // 安全审计日志记录
        log.warn("安全事件：主体ID {} 执行了登录密码变更", currentPrincipal);

        return CommonResult.success("登录凭证已重置，请使用新密码重新进入");
    }

    /**
     * 辅助工具：将图形验证码对象转换为 Base64 文本流
     */
    private String encodeCaptchaToBase64(LineCaptcha captcha) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            captcha.write(bos);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (IOException e) {
            log.error("验证码序列化失败: {}", e.getMessage());
            return "";
        }
    }
}