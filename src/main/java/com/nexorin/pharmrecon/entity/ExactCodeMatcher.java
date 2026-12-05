package com.nexorin.pharmrecon.entity;

import java.util.List;

/**
 * 确定性基线 v1：院内码 / 医保 23 位码精确对齐。
 * 模型必须相对它证明增量价值；两者皆空时进候选集匹配。
 */
public final class ExactCodeMatcher {

    private final DrugDictionary dictionary;

    public ExactCodeMatcher(DrugDictionary dictionary) {
        this.dictionary = dictionary;
    }

    /** 精确匹配结果 */
    public record Match(DrugCandidate candidate, String via) {
    }

    /** 按院内码精确对齐 */
    public Match byHisCode(String hisCode) {
        if (hisCode == null || hisCode.isBlank()) {
            return null;
        }
        for (DrugCandidate c : dictionary.all()) {
            if (hisCode.equals(c.drugCodeHis())) {
                return new Match(c, "院内码");
            }
        }
        return null;
    }

    /** 按医保 23 位码精确对齐（结构不合法的编码不得进入匹配） */
    public Match byNhsaCode(String nhsaCode) {
        if (!CodeStructureChecker.isValidNhsaCode(nhsaCode)) {
            return null;
        }
        for (DrugCandidate c : dictionary.all()) {
            if (nhsaCode.equals(c.drugCodeNhsa())) {
                return new Match(c, "医保23位码");
            }
        }
        return null;
    }

    /** 依次尝试院内码、医保码；都没有返回 null（交候选集/模型归并） */
    public Match match(String hisCode, String nhsaCode) {
        Match m = byHisCode(hisCode);
        return m != null ? m : byNhsaCode(nhsaCode);
    }

    /** 编码缺位判定：两者皆空 → 需要候选集匹配 */
    public static boolean bothAbsent(String hisCode, String nhsaCode) {
        return (hisCode == null || hisCode.isBlank()) && (nhsaCode == null || nhsaCode.isBlank());
    }
}
