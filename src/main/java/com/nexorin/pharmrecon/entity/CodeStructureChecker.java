package com.nexorin.pharmrecon.entity;

import java.util.regex.Pattern;

/**
 * 药品编码结构校验：医保 23 位码首位大写 X + 位数 + 字符集。
 * 依据 domain/dictionaries/医保编码规则_ICD与药品.md 医保发〔2019〕55号 附件第 4 部分
 * 「1 药品识别码 1 位大写字母 X；2 药品类别码 4 层级共 5 位」。
 */
public final class CodeStructureChecker {

    /** 医保药品编码：首位 X + 22 位（字母数字），总长 23 */
    private static final Pattern NHSA_CODE = Pattern.compile("^X[A-Z0-9]{22}$");

    private CodeStructureChecker() {
    }

    /** 结构校验：合法返回 true */
    public static boolean isValidNhsaCode(String code) {
        return code != null && NHSA_CODE.matcher(code).matches();
    }

    /** 结构不合法的原因（点名缺什么），合法返回 null */
    public static String invalidReason(String code) {
        if (code == null || code.isBlank()) {
            return "医保编码缺位";
        }
        if (code.length() != 23) {
            return "医保编码位数应为 23，实际 " + code.length();
        }
        if (code.charAt(0) != 'X') {
            return "医保编码首位应为大写 X，实际 '" + code.charAt(0) + "'";
        }
        if (!NHSA_CODE.matcher(code).matches()) {
            return "医保编码字符集非法（只允许大写字母与数字）";
        }
        return null;
    }
}
