package com.nexorin.pharmrecon.entity;

import java.math.BigDecimal;

/**
 * 候选条目结构：只来自院内药品字典，模型不得自由生成药名。
 * 字段 = 院内码 / 医保 23 位码 / 通用名 / 别名 / 剂型 / 规格 / 包装比 / 计量单位。
 */
public record DrugCandidate(
        String drugCodeHis,
        String drugCodeNhsa,
        String genericName,
        String aliasNames,
        String dosageForm,
        String specText,
        BigDecimal packageRatio,
        String baseUnit) {

    public String label() {
        return drugCodeHis + " " + genericName + " " + dosageForm + " " + specText;
    }
}
