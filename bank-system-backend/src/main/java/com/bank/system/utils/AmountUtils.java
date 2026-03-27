package com.bank.system.utils;

import cn.hutool.core.convert.Convert;

public class AmountUtils {
    /**
     * 将数字金额转为中文大写
     */
    public static String toChinese(double amount) {
        // 直接使用 Hutool 提供的工具类，专业且准确
        return Convert.digitToChinese(amount);
    }
}