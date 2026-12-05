package com.nexorin.pharmrecon.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 数值清洗：真实导出里的千分位逗号、货币符号、全角数字、空值占位符。
 * 解析不出来时返回 null（调用方据此判「脏行」并定位行号），绝不猜值。
 */
public final class NumberCleaner {

    private NumberCleaner() {
    }

    /** 空值占位符：-、—、/、无、N/A、待补 等一律按空处理 */
    public static boolean isBlankValue(String raw) {
        if (raw == null) {
            return true;
        }
        String v = raw.trim();
        if (v.isEmpty()) {
            return true;
        }
        switch (v) {
            case "-", "—", "–", "/", "无", "N/A", "NA", "null", "NULL", "待补", "待核":
                return true;
            default:
                return false;
        }
    }

    /** 数值清洗并解析；解析不出来返回 null */
    public static BigDecimal parseNumber(String raw) {
        if (isBlankValue(raw)) {
            return null;
        }
        String v = toHalfWidth(raw.trim());
        StringBuilder sb = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == ',' || c == '，' || Character.isWhitespace(c)) {
                continue;
            }
            if (c == '¥' || c == '￥' || c == '$' || c == '元' || c == ' ') {
                continue;
            }
            sb.append(c);
        }
        String cleaned = sb.toString();
        if (cleaned.isEmpty() || cleaned.equals("-") || cleaned.equals("+")) {
            return null;
        }
        try {
            return new BigDecimal(cleaned).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 全角数字/符号转半角 */
    public static String toHalfWidth(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '０' && c <= '９') {
                sb.append((char) (c - '０' + '0'));
            } else if (c == '．' || c == '。') {
                sb.append('.');
            } else if (c == '－' || c == '—') {
                sb.append('-');
            } else if (c == '＋') {
                sb.append('+');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
