package com.bank.system.interceptor;

import cn.hutool.core.util.StrUtil;
import com.bank.system.utils.JwtUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.PrintWriter;
import java.util.Optional;

/**
 * 银行内控系统安全网关：执行 JWT 访问令牌准入校验
 */
@Slf4j
@Component
public class JwtInterceptor implements HandlerInterceptor {

    private static final String AUTH_HEADER = "Authorization";
    private static final String SCHEME_BEARER = "Bearer ";
    private static final String ATTR_USER_ID = "currentUserId";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 过滤跨域预检请求（CORS Preflight）
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        // 提取并清洗请求头中的凭证信息
        String rawHeader = request.getHeader(AUTH_HEADER);
        log.debug("[安全网关] 截获入库请求，凭证长度: {}", Optional.ofNullable(rawHeader).map(String::length).orElse(0));

        // 准入逻辑判定
        String token = resolveToken(rawHeader);
        if (StrUtil.isBlank(token)) {
            handleUnauthorized(response, "Identity token is missing.");
            return false;
        }

        // 验证令牌签名及有效期
        if (!JwtUtils.validateToken(token)) {
            log.warn("[安全网关] 令牌校验未通过: {}", rawHeader);
            handleUnauthorized(response, "Voucher expired or corrupted.");
            return false;
        }

        // 解析主体身份标识并透传至业务上下文
        Long principalId = JwtUtils.getUserIdFromToken(token);
        request.setAttribute(ATTR_USER_ID, principalId);

        log.info("[安全网关] 身份核验通过，当前主体 ID: {}", principalId);
        return true;
    }

    /**
     * 解析请求头中的令牌，兼容 Bearer 规范
     */
    private String resolveToken(String header) {
        if (header != null && header.startsWith(SCHEME_BEARER)) {
            return header.substring(SCHEME_BEARER.length()).trim();
        }
        return header;
    }

    /**
     * 构造标准 401 认证失败回执
     */
    private void handleUnauthorized(HttpServletResponse response, String message) throws Exception {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json; charset=utf-8");
        response.setCharacterEncoding("UTF-8");

        try (PrintWriter writer = response.getWriter()) {
            // 采用 JSON 结构，避免引入额外的 DTO
            String jsonResponse = String.format("{\"code\": 401, \"message\": \"%s\", \"timestamp\": %d}",
                    message, System.currentTimeMillis());
            writer.write(jsonResponse);
            writer.flush();
        }
    }
}