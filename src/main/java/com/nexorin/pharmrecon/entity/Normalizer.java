package com.nexorin.pharmrecon.entity;

import java.util.regex.Pattern;

/**
 * 后缀剥离：剥离规格与剂型尾缀，保留原始文本 drug_text_raw 不改写。
 * 模式：0.25g×24粒 / 胶囊 / 注射液 等。确定性基线的一段。
 */
public final class Normalizer {

    private static final Pattern SPEC_TAIL = Pattern.compile(
            "[0-9]+(?:\\.[0-9]+)?\\s*(?:g|mg|ug|ml|IU|万IU)\\s*[×xX*]\\s*[0-9]+\\s*(?:粒|片|支|袋|瓶|丸|枚)?");
    private static final Pattern DOSAGE_TAIL = Pattern.compile(
            "(注射液|注射剂|胶囊剂|胶囊|片剂|颗粒剂|颗粒|口服液|散剂|乳膏|软膏|凝胶|滴眼液|粉针剂|冻干粉)");
    private static final Pattern SIZE_ONLY = Pattern.compile(
            "[0-9]+(?:\\.[0-9]+)?\\s*(?:g|mg|ug|ml|IU)");

    private Normalizer() {
    }

    /** 剥离规格与剂型尾缀，返回可比的通用名主干（小写、去空白） */
    public static String stripTail(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        s = SPEC_TAIL.matcher(s).replaceAll("");
        s = DOSAGE_TAIL.matcher(s).replaceAll("");
        s = SIZE_ONLY.matcher(s).replaceAll("");
        return s.replaceAll("\\s+", "").toLowerCase();
    }

    /** 提取剂型（剥离前的原文里若含剂型词则返回） */
    public static String dosageForm(String raw) {
        if (raw == null) {
            return "";
        }
        var m = DOSAGE_TAIL.matcher(raw);
        return m.find() ? m.group() : "";
    }

    /** 提取规格文本（含数字+单位+×N 的那段） */
    public static String specText(String raw) {
        if (raw == null) {
            return "";
        }
        var m = SPEC_TAIL.matcher(raw);
        if (m.find()) {
            return m.group();
        }
        var m2 = SIZE_ONLY.matcher(raw);
        return m2.find() ? m2.group() : "";
    }
}
