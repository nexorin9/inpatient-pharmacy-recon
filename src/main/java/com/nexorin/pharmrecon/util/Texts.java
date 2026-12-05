package com.nexorin.pharmrecon.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** 文本与时间的小工具。 */
public final class Texts {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private Texts() {
    }

    public static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    /** 截断到上限并标注省略 */
    public static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, Math.max(0, max - 1)) + "…";
    }

    /** 解析多种现场日期写法；解析不出来返回 null */
    public static LocalDateTime parseDateTime(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        String v = raw.trim();
        try {
            if (v.length() > 10 && (v.charAt(10) == ' ' || v.charAt(10) == 'T')) {
                String body = v.replace('T', ' ').trim();
                if (body.length() == 19) {
                    return LocalDateTime.parse(body, DATE_TIME);
                }
                if (body.length() == 16) {
                    return LocalDateTime.parse(body, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                }
            }
            return java.time.LocalDate.parse(v.substring(0,  10), DATE).atStartOfDay();
        } catch (DateTimeParseException | StringIndexOutOfBoundsException e) {
            return null;
        }
    }
}
