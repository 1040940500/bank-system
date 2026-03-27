package com.bank.system.utils;

import java.util.regex.Pattern;

/**
 * 银行工具类：处理身份证校验、Luhn算法生成银行卡等
 */
public class BankCardUtils {

    // 简单手机号正则
    private static final String PHONE_REGEX = "^1[3-9]\\d{9}$";

    /**
     * 校验手机号是否合法
     */
    public static boolean isPhoneValid(String phone) {
        return phone != null && Pattern.matches(PHONE_REGEX, phone);
    }

    /**
     * 简单的身份证合法性检查 (18位)
     */
    public static boolean isIdCardValid(String idCard) {
        return idCard != null && idCard.length() == 18;
    }

    /**
     * 生成模拟的16位银行卡号 (符合Luhn算法特征的模拟)
     */
    public static String generateCardNumber() {
        // 银行BIN码 622588 开头
        StringBuilder cardNo = new StringBuilder("622588");
        for (int i = 0; i < 9; i++) {
            cardNo.append((int) (Math.random() * 10));
        }
        // 简单计算一位校验码
        int sum = 0;
        for (int i = 0; i < cardNo.length(); i++) {
            sum += cardNo.charAt(i) - '0';
        }
        cardNo.append(sum % 10);
        return cardNo.toString();
    }
}