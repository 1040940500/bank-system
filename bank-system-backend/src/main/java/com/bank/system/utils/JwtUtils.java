package com.bank.system.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * JWT 令牌工具类
 */
@Component
public class JwtUtils {

    // 定义静态变量供全局使用
    private static String SECRET;
    private static long EXPIRATION;

    /**
     * 通过 setter 方法注入 yml 中的配置
     * 注意：方法不能是 static，但变量是 static
     */
    @Value("${bank.jwt.secret}")
    public void setSecret(String secret) {
        JwtUtils.SECRET = secret;
    }

    @Value("${bank.jwt.expire}")
    public void setExpiration(long expiration) {
        // yml 里配置的是秒，转化为毫秒
        JwtUtils.EXPIRATION = expiration * 1000L;
    }

    /**
     * 生成令牌
     */
    public static String generateToken(Long userId, String phone) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("phone", phone);

        return Jwts.builder()
                .setClaims(claims)
                .setIssuedAt(new Date()) // 签发时间
                .setExpiration(new Date(System.currentTimeMillis() + EXPIRATION))
                .signWith(SignatureAlgorithm.HS512, SECRET)
                .compact();
    }

    /**
     * 从 Token 中获取用户ID
     */
    public static Long getUserIdFromToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .setSigningKey(SECRET)
                    .parseClaimsJws(token)
                    .getBody();
            return Long.valueOf(claims.get("userId").toString());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 校验 Token 是否有效
     */
    public static boolean validateToken(String token) {
        try {
            Jwts.parser().setSigningKey(SECRET).parseClaimsJws(token);
            return true;
        } catch (Exception e) {
            System.err.println("JWT 校验失败原因: " + e.getMessage());
            return false;
        }
    }
}